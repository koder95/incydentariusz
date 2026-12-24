package pl.koder95.incydentariusz.web.view;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.MarkdownRenderer;
import pl.koder95.incydentariusz.federation.ForeignIncident;
import pl.koder95.incydentariusz.federation.IncidentMessage;
import pl.koder95.incydentariusz.incident.Diagnosis;
import pl.koder95.incydentariusz.incident.IncidentAffected;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.incident.LeakedData;
import pl.koder95.incydentariusz.incident.RelatedIncidents.Related;
import pl.koder95.incydentariusz.incident.TimelineEntry;
import pl.koder95.incydentariusz.organization.IncidentGroup;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.taxonomy.Category;
import pl.koder95.incydentariusz.taxonomy.CategoryService.CategoryNode;
import pl.koder95.incydentariusz.web.view.Views.Group;
import pl.koder95.incydentariusz.web.view.Views.Incident;
import pl.koder95.incydentariusz.web.view.Views.IncidentDetail;
import pl.koder95.incydentariusz.web.view.Views.Org;
import pl.koder95.incydentariusz.web.view.Views.Project;
import pl.koder95.incydentariusz.web.view.Views.RemediationReport;

/**
 * Zamienia encje modułu logiki na płaskie modele widoków: daty jako tekst w strefie serwisu,
 * statusy jako {@link Chip}, Markdown jako bezpieczny HTML.
 */
@Component
public class ViewMapper {

  private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");

  private static final DateTimeFormatter DISPLAY_DAY = DateTimeFormatter.ofPattern("dd.MM.yyyy");

  private final IncydentariuszProperties properties;
  private final MarkdownRenderer markdown;

  ViewMapper(IncydentariuszProperties properties, MarkdownRenderer markdown) {
    this.properties = properties;
    this.markdown = markdown;
  }

  /**
   * Incydent na listę. Kategorie są puste, bo wyniki wyszukiwania ich nie pobierają.
   *
   * @param incident incydent z organizacją, grupą i projektem
   * @return model wiersza listy
   */
  public Incident summary(pl.koder95.incydentariusz.incident.Incident incident) {
    return incident(incident, List.of(), List.of());
  }

  /**
   * Incydent z kategoriami, bez dodatkowych podmiotów, które należą do szczegółów (R-INC-10).
   *
   * @param incident incydent pobrany razem z kategoriami
   * @return model nagłówka i szczegółów
   */
  public Incident full(pl.koder95.incydentariusz.incident.Incident incident) {
    return incident(
        incident,
        incident.getCategories().stream().map(Category::getName).sorted().toList(),
        List.of());
  }

  private Incident incident(
      pl.koder95.incydentariusz.incident.Incident incident,
      List<String> categories,
      List<String> alsoAffected) {
    Organization org = incident.getOwnerOrganization();
    String affected =
        incident.getProject() == null
            ? org.getName()
            : org.getName() + " / " + incident.getProject().getName();
    return new Incident(
        incident.getPublicId(),
        incident.getTitle(),
        incident.getSummary(),
        Chip.of(incident.getSeverity()),
        Chip.of(incident.getStatus()),
        org.getSlug(),
        org.getName(),
        incident.getGroup().getSlug(),
        incident.getGroup().getName(),
        display(incident.getDetectedAt(), incident.isDetectedDateOnly()),
        display(incident.getUpdatedAt()),
        categories,
        Stream.concat(Stream.of(affected), alsoAffected.stream()).toList(),
        0,
        null);
  }

  /**
   * Szczegóły incydentu bez treści ukrytej przed osobami spoza organizacji: zostaje nagłówek i
   * podsumowanie, a opis, diagnoza i listy są puste. Ukryta treść w ogóle nie trafia do szablonu.
   */
  public IncidentDetail withheldDetail(pl.koder95.incydentariusz.incident.Incident incident) {
    return new IncidentDetail(
        full(incident),
        markdown.render(incident.getSummary()),
        null,
        null,
        null,
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        new RemediationReport(
            false,
            null,
            null,
            null,
            List.of(),
            List.of(),
            List.of(),
            false,
            false,
            "Szczegóły są ukryte."),
        null);
  }

  /**
   * Pełne szczegóły incydentu.
   *
   * @param incident incydent z kategoriami
   * @param diagnosis oś czasu, IoC i źródła
   * @param vulnerabilities CVE/CWE widoczne dla oglądającego (zob. {@link RemediationViews})
   * @param remediation raport naprawczy widoczny dla oglądającego
   * @param team czy oglądający jest w zespole; tylko on widzi niepotwierdzone podmioty i autorów
   *     wpisów osi czasu
   * @param related powiązane incydenty
   * @param revisions historia zmian widoczna dla oglądającego
   * @return model strony szczegółów
   */
  public IncidentDetail detail(
      pl.koder95.incydentariusz.incident.Incident incident,
      Diagnosis diagnosis,
      List<Views.VulnerabilityLink> vulnerabilities,
      RemediationReport remediation,
      boolean team,
      List<Related> related,
      List<Views.Revision> revisions) {
    String description = incident.getDescriptionMd();
    return new IncidentDetail(
        incident(
            incident,
            incident.getCategories().stream().map(Category::getName).sorted().toList(),
            incident.getAffected().stream()
                .filter(a -> team || a.isPublic())
                .map(ViewMapper::affected)
                .sorted()
                .toList()),
        markdown.render(description == null ? incident.getSummary() : description),
        markdown.render(incident.getImpact()),
        markdown.render(incident.getRootCause()),
        markdown.render(incident.getRecommendations()),
        days(
            diagnosis.timeline(),
            TimelineEntry::getOccurredAt,
            e ->
                new Views.TimelineEntry(
                    DiagnosisForms.key(DiagnosisForms.TIMELINE, e.getId()),
                    e.isDateOnly() ? "" : time(e.getOccurredAt()).toString(),
                    Chip.of(e.getType()),
                    markdown.render(e.getTextMd()),
                    // Goście widzą tylko przebieg, bez nazwisk zespołu (R-DIAG-1).
                    !team || e.getAuthor() == null ? "" : e.getAuthor().getDisplayName())),
        diagnosis.iocs().stream()
            .map(x ->
                new Views.Ioc(
                    DiagnosisForms.key(DiagnosisForms.IOCS, x.getId()),
                    DiagnosisForms.label(x.getType()),
                    x.getValue(),
                    x.getNote() == null ? "" : x.getNote(),
                    "/incidents?ioc=" + URLEncoder.encode(x.getValue(), StandardCharsets.UTF_8)))
            .toList(),
        diagnosis.references().stream()
            .map(r ->
                new Views.Reference(
                    DiagnosisForms.key(DiagnosisForms.REFERENCES, r.getId()),
                    r.getLabel(),
                    r.getUrl()))
            .toList(),
        vulnerabilities,
        related.stream()
            .map(r -> new Views.RelatedIncident(r.publicId(), r.title(), reason(r)))
            .toList(),
        revisions,
        remediation,
        leakedData(incident.getLeakedData(), incident.getLeakedDataNote()));
  }

  /**
   * Organizacja na listę i do nagłówka.
   *
   * @param org organizacja
   * @param incidentCounts liczby incydentów według identyfikatora organizacji
   * @param projectCount liczba projektów
   * @param reserved czy slug organizacji jest zastrzeżony
   * @return model organizacji
   */
  public Org org(
      Organization org,
      Map<Long, Long> incidentCounts,
      int projectCount,
      boolean reserved,
      String managedBy) {
    return new Org(
        org.getSlug(),
        org.getCode(),
        org.getName(),
        org.getDescription(),
        org.getWebsite(),
        org.isVerified(),
        reserved,
        count(incidentCounts, org.getId()),
        projectCount,
        managedBy);
  }

  /**
   * Grupa incydentów.
   *
   * @param group grupa
   * @param incidentCounts liczby incydentów według identyfikatora grupy
   * @return model grupy
   */
  public Group group(IncidentGroup group, Map<Long, Long> incidentCounts) {
    return new Group(
        group.getOrganization().getSlug(),
        group.getSlug(),
        group.getCode(),
        group.getName(),
        group.getDescription(),
        count(incidentCounts, group.getId()),
        group.isArchived());
  }

  /**
   * Projekt organizacji.
   *
   * @param project projekt
   * @param incidentCounts liczby incydentów według identyfikatora projektu
   * @return model projektu
   */
  public Project project(
      pl.koder95.incydentariusz.project.Project project, Map<Long, Long> incidentCounts) {
    return new Project(
        project.getOrganization().getSlug(),
        project.getSlug(),
        project.getName(),
        project.getRepoUrl(),
        count(incidentCounts, project.getId()));
  }

  /**
   * Drzewo kategorii w postaci używanej przez szablony.
   *
   * @param nodes kategorie główne
   * @return kategorie z podkategoriami
   */
  public List<Views.Category> categories(List<CategoryNode> nodes) {
    return nodes.stream()
        .map(n ->
            new Views.Category(
                n.slug(), n.name(), n.description(), n.dataLeak(), categories(n.children())))
        .toList();
  }

  /**
   * Status jako opcja listy wyboru (np. dozwolone przejścia).
   *
   * @param status status
   * @return opcja z polską etykietą
   */
  public Views.Option option(IncidentStatus status) {
    return new Views.Option(status.name(), Chip.of(status).label(), false);
  }

  /**
   * Chwila w formacie wyświetlanym, w strefie serwisu.
   *
   * @param instant chwila albo {@code null}
   * @return np. {@code 28.11.2026 09:14} albo {@code null}
   */
  public String display(Instant instant) {
    return instant == null ? null : DISPLAY.format(instant.atZone(properties.timeZone()));
  }

  /** Chwila do pokazania; {@code dateOnly} oznacza, że znany jest tylko dzień. */
  public String display(Instant instant, boolean dateOnly) {
    return instant == null || !dateOnly
        ? display(instant)
        : DISPLAY_DAY.format(instant.atZone(properties.timeZone()));
  }

  /** Wpisy osi czasu pogrupowane według dni w strefie serwisu. */
  private <T> List<Views.TimelineDay> days(
      List<T> events, Function<T, Instant> at, Function<T, Views.TimelineEntry> entry) {
    Map<LocalDate, List<Views.TimelineEntry>> days = new TreeMap<>();
    for (T event : events) {
      days.computeIfAbsent(day(at.apply(event)), d -> new ArrayList<>()).add(entry.apply(event));
    }
    return days.entrySet().stream()
        .map(d ->
            new Views.TimelineDay(
                DISPLAY_DAY.format(d.getKey()), d.getKey().toString(), d.getValue()))
        .toList();
  }

  /** Dzień chwili w strefie serwisu. */
  public LocalDate day(Instant instant) {
    return instant == null ? null : LocalDate.ofInstant(instant, properties.timeZone());
  }

  /** Godzina chwili w strefie serwisu, z dokładnością do minuty. */
  public LocalTime time(Instant instant) {
    return instant == null
        ? null
        : LocalTime.ofInstant(instant, properties.timeZone()).truncatedTo(ChronoUnit.MINUTES);
  }

  /** Chwila w strefie serwisu; bez godziny to południe, żeby inna strefa nie zmieniła dnia. */
  public Instant instant(LocalDate day, LocalTime time) {
    return day == null ? null : instant(day.atTime(time == null ? LocalTime.NOON : time));
  }

  /**
   * Data i godzina jako chwila w strefie serwisu.
   *
   * @param local wartość pola albo {@code null}
   * @return chwila albo {@code null}
   */
  public Instant instant(LocalDateTime local) {
    return local == null ? null : local.atZone(properties.timeZone()).toInstant();
  }

  /**
   * Cudzy incydent pobrany z centrali. Treść jest sanityzowana tak samo jak lokalna, a odnośniki
   * inne niż https są pomijane.
   */
  public Views.CentralIncident central(ForeignIncident f, String url) {
    IncidentMessage i = f.content();
    IncidentMessage.Report report = i.report();
    return new Views.CentralIncident(
        f.id(),
        url,
        i.title(),
        Chip.of(i.severity()),
        Chip.of(i.status()),
        f.organizationName(),
        i.group().name(),
        i.project() == null ? null : i.project().name(),
        display(i.detectedAt(), Boolean.TRUE.equals(i.detectedDateOnly())),
        display(i.updatedAt()),
        f.categories(),
        f.affected(),
        markdown.render(i.description() == null ? i.summary() : i.description()),
        markdown.render(i.impact()),
        markdown.render(i.rootCause()),
        markdown.render(i.recommendations()),
        days(
            i.timeline(),
            IncidentMessage.Event::occurredAt,
            e ->
                new Views.TimelineEntry(
                    null,
                    Boolean.TRUE.equals(e.dateOnly()) ? "" : time(e.occurredAt()).toString(),
                    Chip.of(e.type()),
                    markdown.render(e.text()),
                    "")),
        i.iocs().stream()
            .map(x ->
                new Views.Ioc(
                    null,
                    DiagnosisForms.label(x.type()),
                    x.value(),
                    x.note() == null ? "" : x.note(),
                    "/incidents/central?ioc="
                        + URLEncoder.encode(x.value(), StandardCharsets.UTF_8)))
            .toList(),
        i.references().stream()
            .filter(r -> r.url() != null && r.url().startsWith("https://"))
            .map(r -> new Views.Reference(null, r.label(), r.url()))
            .toList(),
        report == null
            ? null
            : new Views.CentralReport(
                display(report.publishedAt()),
                markdown.render(report.summary()),
                report.vulnerabilities().stream()
                    .map(v ->
                        new Views.VulnerabilityLink(
                            v.id(),
                            v.kind().name(),
                            v.title(),
                            RemediationViews.score(v.cvss()),
                            Chip.of(v.status()),
                            v.fixedVersion(),
                            v.note(),
                            null))
                    .toList()),
        leakedData(i.leakedData(), i.leakedDataNote()));
  }

  private static Views.LeakedDataView leakedData(Collection<LeakedData> kinds, String note) {
    return kinds.isEmpty()
        ? null
        : new Views.LeakedDataView(kinds.stream().sorted().map(LeakedData::label).toList(), note);
  }

  private static String affected(IncidentAffected a) {
    if (a.isHidden()) {
      return a.getName() + " (ukryte przez centralę)";
    }
    return switch (a.getStatus()) {
      case CONFIRMED -> a.getName();
      case PENDING -> a.getName() + " (czeka na potwierdzenie)";
      case REJECTED -> a.getName() + " (odrzucone przez organizację)";
    };
  }

  private static String reason(Related r) {
    List<String> shared = new ArrayList<>();
    if (r.sharedIocs() > 0) {
      shared.add("IoC: " + r.sharedIocs());
    }
    if (r.sharedParties() > 0) {
      shared.add("podmioty: " + r.sharedParties());
    }
    if (r.sharedCategories() > 0) {
      shared.add("kategorie: " + r.sharedCategories());
    }
    return "Wspólne " + String.join(", ", shared);
  }

  private static int count(Map<Long, Long> counts, Long id) {
    return counts.getOrDefault(id, 0L).intValue();
  }
}
