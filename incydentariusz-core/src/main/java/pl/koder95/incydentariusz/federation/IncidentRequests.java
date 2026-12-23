package pl.koder95.incydentariusz.federation;

import jakarta.validation.Valid;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.common.Slugs;
import pl.koder95.incydentariusz.incident.IncidentDetails;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.organization.IncidentGroup;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.user.AppUser;
import tools.jackson.databind.json.JsonMapper;

/**
 * Żądania utworzenia incydentu, przechowywane w centrali (R-FED-8). Centrala nie nadaje im numerów
 * ani nie łączy się z informatorem: ten sam je pobiera i odsyła wynik. Uprawnienia osób sprawdza
 * wywołujący.
 */
@Service
@Validated
@Transactional
public class IncidentRequests {

  /** Najwięcej żądań w jednej odpowiedzi; przy największych treściach mieści się w limicie. */
  static final int BATCH = 20;

  private static final int LIST_LIMIT = 100;
  private static final int MAX_GROUPS = 50;
  private static final int NOTE_LENGTH = 1000;

  private static final String SELECT =
      """
      select r.id, o.slug, o.name, r.group_slug, r.author_id, u.display_name, r.state, r.title,
        r.public_id, r.note, r.fetched_at, r.created_at, r.decided_at,
        exists (select 1 from incident i where i.public_id = r.public_id) as known
      from incident_request r join organization o on o.id = r.organization_id
      join app_user u on u.id = r.author_id
      """;

  private static final RowMapper<Entry> ENTRY =
      (rs, n) ->
          new Entry(
              rs.getObject(1, UUID.class),
              rs.getString(2),
              rs.getString(3),
              rs.getString(4),
              rs.getLong(5),
              rs.getString(6),
              RequestState.valueOf(rs.getString(7)),
              rs.getString(8),
              rs.getString(9),
              rs.getString(10),
              CentralLink.instant(rs.getTimestamp(11)) != null,
              CentralLink.instant(rs.getTimestamp(12)),
              CentralLink.instant(rs.getTimestamp(13)),
              rs.getBoolean(14));

  private final JdbcClient jdbc;
  private final IncydentariuszProperties properties;
  private final OrganizationService organizations;
  private final AssignedOrganizations assigned;
  private final IncidentService incidents;
  private final Clock clock;
  private final JsonMapper json = JsonMapper.builder().build();

  IncidentRequests(
      JdbcClient jdbc,
      IncydentariuszProperties properties,
      OrganizationService organizations,
      AssignedOrganizations assigned,
      IncidentService incidents,
      Clock clock) {
    this.jdbc = jdbc;
    this.properties = properties;
    this.organizations = organizations;
    this.assigned = assigned;
    this.incidents = incidents;
    this.clock = clock;
  }

  /**
   * Żądanie na liście.
   *
   * @param group slug grupy albo {@code null}
   * @param title {@code null} po przyjęciu; treść jest wtedy tylko u informatora
   * @param publicId numer nadany przez informatora albo {@code null}
   * @param note przyczyna odmowy albo uwaga do przyjęcia
   * @param fetched czy informator je pobrał; nie można go już wtedy wycofać
   * @param known czy centrala zna już incydent, czyli czy go opublikowano
   */
  public record Entry(
      UUID id,
      String organization,
      String organizationName,
      String group,
      long authorId,
      String author,
      RequestState state,
      String title,
      String publicId,
      String note,
      boolean fetched,
      Instant createdAt,
      Instant decidedAt,
      boolean known) {

    /** Czy można je usunąć: czeka i nikt go nie pobrał albo dostało odmowę. */
    public boolean removable() {
      return state == RequestState.REFUSED || state == RequestState.WAITING && !fetched;
    }
  }

  /** Czy w tej instancji można zgłaszać incydenty cudzym instancjom. */
  public boolean isAvailable() {
    return properties.isCentral();
  }

  /**
   * Zapisuje żądanie. Treść jest sprawdzana od razu, żeby informator nie odmawiał z błahych
   * powodów.
   *
   * @param groupSlug slug grupy; pusty tylko wtedy, gdy centrala nie zna żadnej grupy organizacji
   * @param corrected odrzucone żądanie, które to zastępuje, albo {@code null}
   * @throws RuleViolationException gdy organizacji nie prowadzi informator albo treść jest błędna
   */
  public UUID submit(
      String organizationSlug,
      String groupSlug,
      @Valid IncidentDetails details,
      boolean detailsHidden,
      AppUser author,
      UUID corrected) {
    requireCentral();
    Organization organization = organizations.get(organizationSlug);
    lock(organization);
    if (assigned.informantOf(organization).isEmpty()) {
      throw new RuleViolationException(
          "Incydenty tej organizacji prowadzi już ta instancja. Zgłoś incydent ponownie.");
    }
    String group = Slugs.normalize(groupSlug);
    List<IncidentGroup> groups = open(organization);
    if (group == null ? !groups.isEmpty() : groups.stream().noneMatch(g -> is(g, group))) {
      throw new RuleViolationException("Wybierz grupę incydentów z listy.");
    }
    incidents.check(organization.getSlug(), details);
    if (corrected != null) {
      remove(corrected);
    }
    UUID id = UUID.randomUUID();
    jdbc.sql(
            """
            insert into incident_request
              (id, organization_id, group_slug, author_id, state, title, content, created_at)
            values (:id, :organization, :group, :author, 'WAITING', :title, :content, :now)
            """)
        .param("id", id)
        .param("organization", organization.getId())
        .param("group", group)
        .param("author", author.getId())
        .param("title", details.title().strip())
        .param(
            "content",
            json.writeValueAsString(
                new IncidentRequest(id, organization.getSlug(), group, details, detailsHidden)))
        .param("now", Timestamp.from(clock.instant()))
        .update();
    return id;
  }

  /** Najnowsze żądania wskazanych organizacji. */
  @Transactional(readOnly = true)
  public List<Entry> of(Collection<Long> organizationIds) {
    if (!isAvailable() || organizationIds.isEmpty()) {
      return List.of();
    }
    return jdbc.sql(
            SELECT
                + " where r.organization_id in (:organizations)"
                + " order by r.created_at desc, r.id limit "
                + LIST_LIMIT)
        .param("organizations", organizationIds)
        .query(ENTRY)
        .list();
  }

  @Transactional(readOnly = true)
  public Optional<Entry> find(UUID id) {
    return isAvailable()
        ? jdbc.sql(SELECT + " where r.id = :id").param("id", id).query(ENTRY).optional()
        : Optional.empty();
  }

  /** Treść do poprawienia po odmowie; pusta w każdym innym stanie. */
  @Transactional(readOnly = true)
  public Optional<IncidentRequest> refused(UUID id) {
    return jdbc.sql("select content from incident_request where id = :id and state = 'REFUSED'")
        .param("id", id)
        .query(String.class)
        .optional()
        .map(content -> json.readValue(content, IncidentRequest.class));
  }

  /**
   * Usuwa żądanie, którego informator jeszcze nie pobrał albo na które odmówił. Pobranego nie można
   * wycofać, bo szkic mógł już powstać.
   */
  public void remove(UUID id) {
    int removed =
        jdbc.sql(
                """
                delete from incident_request
                where id = :id and (state = 'REFUSED' or state = 'WAITING' and fetched_at is null)
                """)
            .param("id", id)
            .update();
    if (removed == 0) {
      throw new RuleViolationException(
          "Tego zgłoszenia nie można już wycofać: odebrała je instancja prowadząca organizację.");
    }
  }

  /** Ile żądań czeka na informatora; trafia do nagłówka odpowiedzi. */
  @Transactional(readOnly = true)
  public int pending(Informant informant) {
    return jdbc.sql("select count(*) from incident_request r where " + MINE)
        .param("informant", informant.getId())
        .query(Integer.class)
        .single();
  }

  /** Raz pobrane żądanie zostaje przy tym samym informatorze, także po zmianie przypisania. */
  private static final String MINE =
      """
      r.state = 'WAITING' and (r.informant_id = :informant or r.informant_id is null
        and exists (select 1 from informant_organization a
          where a.organization_id = r.organization_id and a.informant_id = :informant))
      """;

  /** Oddaje informatorowi czekające żądania. Dopóki nie odpowie, dostaje je ponownie. */
  public IncidentRequest.Page fetch(Informant informant) {
    requireCentral();
    List<UUID> ids =
        jdbc.sql(
                "select r.id from incident_request r where "
                    + MINE
                    + " order by r.fetched_at nulls first, r.created_at limit "
                    + BATCH
                    + " for update")
            .param("informant", informant.getId())
            .query(UUID.class)
            .list();
    if (ids.isEmpty()) {
      return new IncidentRequest.Page(List.of());
    }
    jdbc.sql(
            """
            update incident_request set informant_id = :informant, fetched_at = :now
            where id in (:ids)
            """)
        .param("informant", informant.getId())
        .param("now", Timestamp.from(clock.instant()))
        .param("ids", ids)
        .update();
    return new IncidentRequest.Page(
        jdbc
            .sql("select content from incident_request where id in (:ids) order by created_at")
            .param("ids", ids)
            .query(String.class)
            .list()
            .stream()
            .map(content -> json.readValue(content, IncidentRequest.class))
            .toList());
  }

  /**
   * Zapisuje odpowiedź informatora. Powtórzona ta sama odpowiedź nic nie zmienia.
   *
   * @throws ResourceNotFoundException gdy informator nie pobrał takiego żądania
   * @throws RuleViolationException gdy odpowiedź jest niepoprawna albo sprzeczna z wcześniejszą
   */
  public void answer(Informant informant, UUID id, IncidentRequest.Answer answer) {
    requireCentral();
    record Row(String organization, String group, RequestState state, String publicId) {}
    Row row =
        jdbc.sql(
                """
                select o.slug, r.group_slug, r.state, r.public_id from incident_request r
                join organization o on o.id = r.organization_id
                where r.id = :id and r.informant_id = :informant for update of r
                """)
            .param("id", id)
            .param("informant", informant.getId())
            .query((rs, n) ->
                new Row(
                    rs.getString(1),
                    rs.getString(2),
                    RequestState.valueOf(rs.getString(3)),
                    rs.getString(4)))
            .optional()
            .orElseThrow(() -> new ResourceNotFoundException("Nie ma takiego żądania."));
    if (answer.publicId() == null) {
      if (row.state() == RequestState.ACCEPTED) {
        throw new RuleViolationException("To żądanie zostało już przyjęte.");
      }
      if (answer.note() == null || answer.note().isBlank()) {
        throw new RuleViolationException("Odmowa wymaga podania przyczyny.");
      }
      addGroups(row.organization(), answer.groups());
      decide(id, RequestState.REFUSED, null, answer.note());
      return;
    }
    if (row.state() == RequestState.ACCEPTED && answer.publicId().equals(row.publicId())) {
      return;
    }
    IncidentId number =
        IncidentId.tryParse(answer.publicId())
            .filter(n -> n.organizationSlug().equals(row.organization()))
            .filter(n -> row.group() == null || n.belongsTo(row.organization(), row.group()))
            .orElseThrow(() -> new RuleViolationException("Numer nie pasuje do żądania."));
    if (row.state() == RequestState.ACCEPTED) {
      throw new RuleViolationException("To żądanie dostało już inny numer.");
    }
    decide(id, RequestState.ACCEPTED, number.format(), answer.note());
  }

  private void decide(UUID id, RequestState state, String publicId, String note) {
    jdbc.sql(
            """
            update incident_request set state = :state, public_id = :number, note = :note,
              decided_at = :now,
              title = case when :state = 'ACCEPTED' then null else title end,
              content = case when :state = 'ACCEPTED' then null else content end
            where id = :id
            """)
        .param("state", state.name())
        .param("number", publicId)
        .param(
            "note",
            note == null || note.isBlank()
                ? null
                : note.strip().substring(0, Math.min(note.strip().length(), NOTE_LENGTH)))
        .param("now", Timestamp.from(clock.instant()))
        .param("id", id)
        .update();
  }

  /** Dzięki temu przy poprawianiu odrzuconego zgłoszenia są już właściwe grupy do wyboru. */
  private void addGroups(String organization, List<IncidentRequest.Group> groups) {
    List<String> known =
        organizations.groups(organization).stream().map(IncidentGroup::getSlug).toList();
    groups.stream()
        .limit(MAX_GROUPS)
        .filter(g -> g.slug() != null && Slugs.ID_PART.matcher(g.slug()).matches())
        .filter(g -> !IncidentGroup.INFORMANT_GROUP_SLUG.equals(g.slug()))
        .filter(g -> g.name() != null && !g.name().isBlank() && g.name().length() <= 100)
        .filter(g -> !known.contains(g.slug()))
        .collect(
            java.util.stream.Collectors.toMap(
                IncidentRequest.Group::slug, IncidentRequest.Group::name, (a, b) -> a))
        .forEach((slug, name) -> organizations.createGroup(organization, slug, name, null));
  }

  private List<IncidentGroup> open(Organization organization) {
    return organizations.groups(organization.getSlug()).stream()
        .filter(g -> !g.isArchived())
        .toList();
  }

  private static boolean is(IncidentGroup group, String slug) {
    return group.getSlug().equals(slug);
  }

  /** Ta sama blokada co przy przypisywaniu organizacji. */
  private void lock(Organization organization) {
    jdbc.sql("select id from organization where id = :id for share")
        .param("id", organization.getId())
        .query(Long.class)
        .single();
  }

  private void requireCentral() {
    if (!isAvailable()) {
      throw new ResourceNotFoundException("Zgłoszenia do innych instancji prowadzi centrala.");
    }
  }
}
