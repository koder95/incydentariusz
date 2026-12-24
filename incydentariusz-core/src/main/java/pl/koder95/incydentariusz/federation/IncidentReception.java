package pl.koder95.incydentariusz.federation;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.ForbiddenException;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.incident.AffectedRuling;
import pl.koder95.incydentariusz.incident.HideRequest;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.incident.IncidentReceiver;
import pl.koder95.incydentariusz.vulnerability.RemediationService;

/**
 * Strona centrali w wymianie danych: przyjmuje incydenty od informatorów i oddaje im decyzje.
 * Informatora rozpoznaje wcześniej {@link InformantService#authenticate}.
 */
@Service
@Transactional
public class IncidentReception {

  private final JdbcClient jdbc;
  private final IncidentReceiver receiver;
  private final RemediationService remediation;
  private final IncydentariuszProperties properties;
  private final Clock clock;

  IncidentReception(
      JdbcClient jdbc,
      IncidentReceiver receiver,
      RemediationService remediation,
      IncydentariuszProperties properties,
      Clock clock) {
    this.jdbc = jdbc;
    this.receiver = receiver;
    this.remediation = remediation;
    this.properties = properties;
    this.clock = clock;
  }

  /**
   * Skąd pochodzi odebrany incydent.
   *
   * @param informant numer {@code INF-NNNN}; tylko dla administracji (R-ROLE-6)
   * @param baseUrl adres instancji z rejestru
   * @param attachments czy informator zgłosił, że incydent ma załączniki
   */
  public record Source(String informant, String baseUrl, boolean attachments) {}

  /** Odebrany incydent na liście informatora. */
  public record Received(String publicId, String title, int revision, Instant at) {}

  /**
   * Przyjmuje incydent.
   *
   * @return {@code false}, gdy ta rewizja była już przyjęta i nic się nie zmieniło
   * @throws ForbiddenException gdy organizacja nie jest przypisana do informatora
   * @throws StaleRevisionException gdy centrala ma nowszą rewizję
   * @throws RuleViolationException gdy treść jest niepoprawna albo numer należy do innego incydentu
   */
  public boolean receive(Informant informant, IncidentId id, IncidentMessage message) {
    requireCentral();
    if (message.organization() == null
        || message.group() == null
        || message.group().slug() == null
        || !id.belongsTo(message.organization(), message.group().slug())) {
      throw new RuleViolationException("Identyfikator nie pasuje do organizacji i grupy.");
    }
    if (message.revision() < 1) {
      throw new RuleViolationException("Brak numeru rewizji.");
    }
    // Ta sama blokada co przy przypisywaniu organizacji i zgłaszaniu w centrali.
    boolean assigned =
        jdbc.sql(
                """
                select o.id from organization o
                where o.slug = :slug and exists (select 1 from informant_organization a
                  where a.organization_id = o.id and a.informant_id = :informant)
                for update
                """)
            .param("slug", id.organizationSlug())
            .param("informant", informant.getId())
            .query(Long.class)
            .optional()
            .isPresent();
    if (!assigned) {
      throw new ForbiddenException("Organizacja nie jest przypisana do tego informatora.");
    }
    record Known(long id, Long informant, Integer revision) {}
    Optional<Known> known =
        jdbc.sql(
                """
                select i.id, r.informant_id, r.revision from incident i
                left join received_incident r on r.incident_id = i.id
                where i.public_id = :id
                """)
            .param("id", id.format())
            .query((rs, n) ->
                new Known(
                    rs.getLong(1), rs.getObject(2, Long.class), rs.getObject(3, Integer.class)))
            .optional();
    if (known.isPresent()) {
      Known k = known.get();
      if (!informant.getId().equals(k.informant())) {
        throw new RuleViolationException("Ten numer ma już inny incydent w centrali.");
      }
      if (message.revision() == k.revision()) {
        return false;
      }
      if (message.revision() < k.revision()) {
        throw new StaleRevisionException(message.revision(), k.revision());
      }
    }
    boolean hadReport = known.isPresent() && remediation.hasReport(known.get().id());
    Set<Long> operated =
        new HashSet<>(
            jdbc.sql("select organization_id from informant_organization where informant_id = :id")
                .param("id", informant.getId())
                .query(Long.class)
                .list());
    Incident incident = receiver.receive(id, message, operated, hadReport);
    remediation.receive(incident, message.report());
    jdbc.sql(
            """
            insert into received_incident
              (incident_id, informant_id, revision, has_attachments, received_at)
            values (:id, :informant, :revision, :attachments, :now)
            on conflict (incident_id) do update set revision = excluded.revision,
              has_attachments = excluded.has_attachments, received_at = excluded.received_at
            """)
        .param("id", incident.getId())
        .param("informant", informant.getId())
        .param("revision", message.revision())
        .param("attachments", message.attachments(), java.sql.Types.BOOLEAN)
        .param("now", Timestamp.from(clock.instant()))
        .update();
    return true;
  }

  /** Zapisuje kontakt informatora i zwraca, co powinien wiedzieć. */
  public SyncReply sync(Informant informant) {
    requireCentral();
    Instant now = clock.instant();
    jdbc.sql("update informant set last_sync_at = :now where id = :id")
        .param("now", Timestamp.from(now))
        .param("id", informant.getId())
        .update();
    List<String> organizations =
        jdbc.sql(
                """
                select o.slug from informant_organization a
                join organization o on o.id = a.organization_id
                where a.informant_id = :id order by o.slug
                """)
            .param("id", informant.getId())
            .query(String.class)
            .list();
    return new SyncReply(informant.getCode(), organizations, rulings(informant), now);
  }

  private List<AffectedRuling> rulings(Informant informant) {
    return jdbc.sql(
            """
            with mine as (
              select i.id, i.public_id, i.owner_organization_id from received_incident r
              join incident i on i.id = r.incident_id
              join informant_organization io on io.organization_id = i.owner_organization_id
                and io.informant_id = r.informant_id
              where r.informant_id = :id)
            select m.public_id, o.slug || coalesce('/' || p.slug, '') as reference, a.status,
              a.hidden, a.hide_request, a.hide_requested_at
            from mine m join incident_affected a on a.incident_id = m.id
            join organization o on o.id = a.organization_id
            left join project p on p.id = a.project_id
            where a.organization_id <> m.owner_organization_id
            union all
            select m.public_id, s.reference, 'SEVERED', false, 'NONE', null
            from mine m join severed_affected s on s.incident_id = m.id
            order by 1, 2
            """)
        .param("id", informant.getId())
        .query((rs, n) ->
            new AffectedRuling(
                rs.getString(1),
                rs.getString(2),
                AffectedRuling.State.valueOf(rs.getString(3)),
                rs.getBoolean(4),
                HideRequest.valueOf(rs.getString(5)),
                CentralLink.instant(rs.getTimestamp(6))))
        .list();
  }

  /** Pochodzenie incydentu; puste dla prowadzonych w tej instancji. */
  @Transactional(readOnly = true)
  public Optional<Source> source(Incident incident) {
    if (!incident.isReceived()) {
      return Optional.empty();
    }
    return jdbc.sql(
            """
            select i.number, i.base_url, coalesce(r.has_attachments, false)
            from received_incident r join informant i on i.id = r.informant_id
            where r.incident_id = :id
            """)
        .param("id", incident.getId())
        .query(
            (rs, n) -> new Source(Informant.code(rs.getInt(1)), rs.getString(2), rs.getBoolean(3)))
        .optional();
  }

  /** Ostatnio odebrane incydenty informatora. */
  @Transactional(readOnly = true)
  public List<Received> latest(Informant informant, int limit) {
    return jdbc.sql(
            """
            select i.public_id, i.title, r.revision, r.received_at
            from received_incident r join incident i on i.id = r.incident_id
            where r.informant_id = :id order by r.received_at desc, i.id desc limit :limit
            """)
        .param("id", informant.getId())
        .param("limit", limit)
        .query((rs, n) ->
            new Received(
                rs.getString(1),
                rs.getString(2),
                rs.getInt(3),
                CentralLink.instant(rs.getTimestamp(4))))
        .list();
  }

  private void requireCentral() {
    if (!properties.isCentral()) {
      throw new IllegalStateException("Incydenty od informatorów przyjmuje tylko centrala.");
    }
  }
}
