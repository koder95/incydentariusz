package pl.koder95.incydentariusz.incident;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.common.Slugs;
import pl.koder95.incydentariusz.federation.IncidentMessage;
import pl.koder95.incydentariusz.organization.IncidentGroup;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.taxonomy.Category;
import pl.koder95.incydentariusz.taxonomy.CategoryRepository;

/**
 * Zapisuje w centrali incydent przysłany przez informatora. Statusu nie sprawdza według dozwolonych
 * przejść, bo te zaszły już u informatora, a część rewizji mogła się połączyć w jedną.
 */
@Component
public class IncidentReceiver {

  /** Starsze publikacje (np. pierwsza synchronizacja) nie wysyłają powiadomień. */
  private static final Duration NEWS_AGE = Duration.ofDays(1);

  private final IncidentRepository incidents;
  private final IncidentService service;
  private final DiagnosisService diagnosis;
  private final RevisionService revisions;
  private final OrganizationService organizations;
  private final CategoryRepository categories;
  private final Validator validator;
  private final JdbcClient jdbc;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  IncidentReceiver(
      IncidentRepository incidents,
      IncidentService service,
      DiagnosisService diagnosis,
      RevisionService revisions,
      OrganizationService organizations,
      CategoryRepository categories,
      Validator validator,
      JdbcClient jdbc,
      ApplicationEventPublisher events,
      Clock clock) {
    this.incidents = incidents;
    this.service = service;
    this.diagnosis = diagnosis;
    this.revisions = revisions;
    this.organizations = organizations;
    this.categories = categories;
    this.validator = validator;
    this.jdbc = jdbc;
    this.events = events;
    this.clock = clock;
  }

  /**
   * Tworzy albo zastępuje treść incydentu.
   *
   * @param operated organizacje prowadzone przez tego informatora; ich potwierdzenie złożone u
   *     niego jest wiążące
   * @param hadReport czy centrala ma już raport naprawczy tego incydentu
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public Incident receive(
      IncidentId id, IncidentMessage message, Set<Long> operated, boolean hadReport) {
    if (message.status() == null || !message.status().isPublic()) {
      throw new RuleViolationException("Centrala nie przyjmuje szkiców.");
    }
    if (message.publishedAt() == null) {
      throw new RuleViolationException("Brak daty publikacji.");
    }
    Organization owner = organizations.get(id.organizationSlug());
    Instant now = clock.instant();
    boolean created = !incidents.existsByPublicId(id.format());
    Incident incident =
        created ? new Incident(id, group(owner, message.group()), null, now) : service.lock(id);
    IncidentStatus previous = incident.getStatus();
    boolean hadDetails = !created && (hadReport || hasDetails(incident));

    project(owner, message.project());
    for (IncidentMessage.Affected a : message.affected()) {
      String[] slugs = slugs(a.reference());
      if (slugs.length == 2 && owner.getSlug().equals(slugs[0])) {
        project(owner, new IncidentMessage.Named(slugs[1], a.projectName()));
      }
    }
    Set<String> severed = created ? Set.of() : severed(incident, message);
    IncidentDetails details = details(message, severed);
    Set<ConstraintViolation<IncidentDetails>> violations = validator.validate(details);
    if (!violations.isEmpty()) {
      throw new RuleViolationException(
          "Niepoprawna treść: "
              + violations.stream()
                  .map(v -> v.getPropertyPath() + " " + v.getMessage())
                  .sorted()
                  .collect(Collectors.joining(", ")));
    }
    Set<Long> knownLinks =
        incident.getAffected().stream().map(IncidentAffected::getId).collect(Collectors.toSet());
    service.apply(incident, details);
    incident.receive(
        message.status(), message.publishedAt(), message.resolvedAt(), message.detailsHidden());
    if (created) {
      incidents.save(incident);
    }
    incidents.flush();
    boolean newEntry =
        diagnosis.replace(incident, message.timeline(), message.iocs(), message.references());
    for (IncidentAffected link : incident.getAffected()) {
      message.affected().stream()
          .filter(a -> link.getReference().equals(a.reference()))
          .findFirst()
          .ifPresent(a -> {
            if (!knownLinks.contains(link.getId())) {
              if (!link.isConfirmed() && operated.contains(link.getOrganization().getId())) {
                link.decide(true, null, now);
              }
              // Decyzja sprzed ukrycia szczegółów, które właśnie wróciły.
              link.hide(a.hidden());
            }
            if (a.hideRequestedAt() != null) {
              link.receiveHideRequest(a.hideRequestedAt(), a.hideReason());
            }
          });
    }

    boolean hasDetails = message.report() != null || hasDetails(incident);
    if (created || hadDetails && !hasDetails) {
      // Szczegóły zniknęły (np. ukryto je u informatora), więc nie mogą zostać w historii.
      revisions.restart(incident);
    } else {
      revisions.changed(incident, null);
    }
    incident.touch(
        message.updatedAt() == null || message.updatedAt().isAfter(now)
            ? now
            : message.updatedAt());
    reserveNumber(incident, id);

    boolean news = !created || message.publishedAt().isAfter(now.minus(NEWS_AGE));
    if (previous != incident.getStatus() && news) {
      events.publishEvent(
          new IncidentStatusChanged(incident.getId(), previous, incident.getStatus(), null));
    } else if (newEntry && hadDetails) {
      events.publishEvent(new TimelineEntryAdded(incident.getId(), null));
    }
    return incident;
  }

  private boolean hasDetails(Incident i) {
    Diagnosis d = diagnosis.of(i);
    return i.getDescriptionMd() != null
        || i.getImpact() != null
        || i.getRootCause() != null
        || i.getRecommendations() != null
        || !i.getLeakedData().isEmpty()
        || !i.getAffected().isEmpty()
        || !d.timeline().isEmpty()
        || !d.iocs().isEmpty()
        || !d.references().isEmpty();
  }

  private IncidentDetails details(IncidentMessage m, Set<String> severed) {
    Set<String> known =
        m.categories().isEmpty()
            ? Set.of()
            : categories.findBySlugIn(new HashSet<>(m.categories())).stream()
                .map(Category::getSlug)
                .collect(Collectors.toSet());
    return new IncidentDetails(
        m.title(),
        m.summary(),
        m.description(),
        m.impact(),
        m.rootCause(),
        m.recommendations(),
        m.severity(),
        m.project() == null ? null : m.project().slug(),
        m.detectedAt(),
        m.occurredAt(),
        known,
        m.affected().stream()
            .map(IncidentMessage.Affected::reference)
            .filter(Predicate.not(severed::contains))
            // Organizacja znana tylko u informatora nie ma w centrali odpowiednika.
            .filter(this::exists)
            .collect(Collectors.toSet()),
        new HashSet<>(m.leakedData()),
        m.leakedDataNote(),
        m.detectedDateOnly(),
        m.occurredDateOnly());
  }

  /** Zerwane powiązania, które informator nadal przysyła; o pozostałych już wie. */
  private Set<String> severed(Incident incident, IncidentMessage message) {
    List<String> sent =
        message.affected().stream().map(IncidentMessage.Affected::reference).toList();
    List<String> all =
        jdbc.sql("select reference from severed_affected where incident_id = :id")
            .param("id", incident.getId())
            .query(String.class)
            .list();
    for (String reference : all) {
      if (!sent.contains(reference)) {
        jdbc.sql("delete from severed_affected where incident_id = :id and reference = :reference")
            .param("id", incident.getId())
            .param("reference", reference)
            .update();
      }
    }
    return all.stream().filter(sent::contains).collect(Collectors.toSet());
  }

  private boolean exists(String reference) {
    String[] slugs = slugs(reference);
    return jdbc.sql(
            """
            select exists (select 1 from organization o where o.slug = :organization
              and (:project = '' or exists (select 1 from project p
                where p.organization_id = o.id and p.slug = :project)))
            """)
        .param("organization", slugs[0])
        .param("project", slugs.length < 2 ? "" : slugs[1])
        .query(Boolean.class)
        .single();
  }

  private static String[] slugs(String reference) {
    if (reference == null || reference.isBlank()) {
      throw new RuleViolationException("Powiązanie bez organizacji.");
    }
    return reference.split("/", 2);
  }

  private IncidentGroup group(Organization owner, IncidentMessage.Named group) {
    String slug = Slugs.normalize(group.slug());
    return organizations.groups(owner.getSlug()).stream()
        .filter(g -> g.getSlug().equals(slug))
        .findFirst()
        .orElseGet(() ->
            IncidentGroup.INFORMANT_GROUP_SLUG.equals(slug)
                ? organizations.createInformantGroup(owner.getSlug())
                : organizations.createGroup(owner.getSlug(), slug, group.name(), null));
  }

  /** Zakłada projekt, którego centrala jeszcze nie zna. */
  private void project(Organization owner, IncidentMessage.Named project) {
    if (project != null
        && organizations.projects(owner.getSlug()).stream()
            .noneMatch(p -> p.getSlug().equals(project.slug()))) {
      organizations.createProject(owner.getSlug(), project.slug(), project.name(), null);
    }
  }

  /** Po zdjęciu przypisania centrala nie może nadać numeru, którego użył informator. */
  private void reserveNumber(Incident incident, IncidentId id) {
    jdbc.sql(
            """
            insert into incident_counter (organization_id, group_id, year, last_value)
            values (:organization, :group, :year, :number)
            on conflict (organization_id, group_id, year)
            do update set last_value = greatest(incident_counter.last_value, excluded.last_value)
            """)
        .param("organization", incident.getOwnerOrganization().getId())
        .param("group", incident.getGroup().getId())
        .param("year", id.year())
        .param("number", id.number())
        .update();
  }
}
