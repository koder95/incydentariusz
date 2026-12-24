package pl.koder95.incydentariusz.federation;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentDetails;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.organization.IncidentGroup;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.taxonomy.Category;
import pl.koder95.incydentariusz.taxonomy.CategoryRepository;

/** Strona informatora: tworzy szkice ze zgłoszeń złożonych w centrali (R-FED-8). */
@Service
@Transactional
public class RequestedIncidents {

  private static final int NOTE_LENGTH = 1000;

  private final JdbcClient jdbc;
  private final IncidentService incidents;
  private final OrganizationService organizations;
  private final CategoryRepository categories;
  private final Clock clock;

  RequestedIncidents(
      JdbcClient jdbc,
      IncidentService incidents,
      OrganizationService organizations,
      CategoryRepository categories,
      Clock clock) {
    this.jdbc = jdbc;
    this.incidents = incidents;
    this.organizations = organizations;
    this.categories = categories;
    this.clock = clock;
  }

  /**
   * Tworzy szkic i w tej samej transakcji zapamiętuje numer żądania, więc zgubiona odpowiedź do
   * centrali nie tworzy drugiego incydentu.
   *
   * @throws pl.koder95.incydentariusz.common.DomainException gdy trzeba odmówić; nic nie powstaje
   */
  IncidentRequest.Answer accept(IncidentRequest request) {
    Optional<IncidentRequest.Answer> known =
        jdbc.sql("select public_id, note from accepted_request where request_id = :id")
            .param("id", request.id())
            .query(
                (rs, n) -> new IncidentRequest.Answer(rs.getString(1), rs.getString(2), List.of()))
            .optional();
    if (known.isPresent()) {
      return known.get();
    }
    if (request.details() == null) {
      throw new RuleViolationException("Zgłoszenie nie ma treści.");
    }
    String group = group(request);
    List<String> skipped = new ArrayList<>();
    IncidentDetails details = known(request, skipped);
    Incident incident =
        incidents.create(request.organization(), group, details, request.detailsHidden(), null);
    String note =
        skipped.isEmpty()
            ? null
            : "Pominięto to, czego nie zna instancja prowadząca organizację: "
                + String.join(", ", skipped)
                + ".";
    if (note != null && note.length() > NOTE_LENGTH) {
      note = note.substring(0, NOTE_LENGTH - 1) + "…";
    }
    jdbc.sql(
            """
            insert into accepted_request (request_id, incident_id, public_id, note, accepted_at)
            values (:id, :incident, :number, :note, :now)
            """)
        .param("id", request.id())
        .param("incident", incident.getId())
        .param("number", incident.getPublicId())
        .param("note", note)
        .param("now", Timestamp.from(clock.instant()))
        .update();
    return new IncidentRequest.Answer(incident.getPublicId(), note, List.of());
  }

  /** Czy incydent zgłoszono w centrali; nie ma wtedy autora w tej instancji. */
  @Transactional(readOnly = true)
  public boolean isRequested(Incident incident) {
    return jdbc.sql("select exists (select 1 from accepted_request where incident_id = :id)")
        .param("id", incident.getId())
        .query(Boolean.class)
        .single();
  }

  /** Grupy, do których można zgłaszać; pusta lista także dla nieznanej organizacji. */
  @Transactional(readOnly = true)
  List<IncidentRequest.Group> groups(String organization) {
    return organizations.list().stream()
        .filter(o -> o.getSlug().equals(organization))
        .flatMap(o -> organizations.groups(o.getSlug()).stream())
        .filter(g -> !g.isArchived() && !IncidentGroup.INFORMANT_GROUP_SLUG.equals(g.getSlug()))
        .map(g -> new IncidentRequest.Group(g.getSlug(), g.getName()))
        .toList();
  }

  private String group(IncidentRequest request) {
    List<IncidentRequest.Group> open = groups(request.organization());
    if (request.group() == null) {
      if (open.size() == 1) {
        return open.getFirst().slug();
      }
      throw new RuleViolationException(
          open.isEmpty()
              ? "Organizacja nie ma tam jeszcze grupy incydentów."
              : "Wybierz grupę incydentów: " + names(open) + ".");
    }
    boolean usable =
        organizations.groups(request.organization()).stream()
            .anyMatch(g -> g.getSlug().equals(request.group()) && !g.isArchived());
    if (!usable) {
      throw new RuleViolationException(
          "Grupa %s nie przyjmuje zgłoszeń. Dostępne grupy: %s."
              .formatted(request.group().toUpperCase(), open.isEmpty() ? "brak" : names(open)));
    }
    return request.group();
  }

  private static String names(List<IncidentRequest.Group> groups) {
    return groups.stream().map(g -> g.slug().toUpperCase()).collect(Collectors.joining(", "));
  }

  /** Treść bez projektu, kategorii i podmiotów nieznanych w tej instancji. */
  private IncidentDetails known(IncidentRequest request, List<String> skipped) {
    IncidentDetails d = request.details();
    String project = d.projectSlug();
    if (project != null && !hasProject(request.organization(), project)) {
      skipped.add("projekt " + project);
      project = null;
    }
    Set<String> found =
        d.categorySlugs().isEmpty()
            ? Set.of()
            : categories.findBySlugIn(d.categorySlugs()).stream()
                .map(Category::getSlug)
                .collect(Collectors.toSet());
    d.categorySlugs().stream()
        .filter(c -> !found.contains(c))
        .sorted()
        .forEach(c -> skipped.add("kategoria " + c));
    Set<String> parties = new HashSet<>();
    for (String reference : d.affected()) {
      String[] slugs = reference.split("/", 2);
      boolean exists =
          organizations.list().stream().anyMatch(o -> o.getSlug().equals(slugs[0]))
              && (slugs.length < 2 || hasProject(slugs[0], slugs[1]));
      if (exists) {
        parties.add(reference);
      } else {
        skipped.add("podmiot " + reference);
      }
    }
    return new IncidentDetails(
        d.title(),
        d.summary(),
        d.descriptionMd(),
        d.impact(),
        d.rootCause(),
        d.recommendations(),
        d.severity(),
        project,
        d.detectedAt(),
        d.occurredAt(),
        found,
        parties,
        d.leakedData(),
        d.leakedDataNote(),
        d.detectedDateOnly(),
        d.occurredDateOnly());
  }

  private boolean hasProject(String organization, String project) {
    return organizations.projects(organization).stream().anyMatch(p -> p.getSlug().equals(project));
  }
}
