package pl.koder95.incydentariusz.incident;

import java.time.Instant;
import java.util.Set;

/**
 * Kryteria wyszukiwania incydentów. Puste pole oznacza brak filtra.
 *
 * @param text tekst wyszukiwania pełnotekstowego (składnia jak w wyszukiwarkach: cudzysłowy, {@code
 *     or}, minus) albo identyfikator incydentu
 * @param severity ważność
 * @param status status
 * @param organizationSlug slug organizacji
 * @param groupSlug slug grupy incydentów (ma sens razem z organizacją)
 * @param projectSlug slug projektu (ma sens razem z organizacją)
 * @param categorySlug slug kategorii
 * @param detectedFrom wykryte nie wcześniej niż
 * @param detectedTo wykryte przed
 * @param ioc wskaźnik kompromitacji; pasuje dokładna wartość po normalizacji
 * @param detailsScope czyje ukryte szczegóły widzi pytający; ogranicza wyniki szukania po IoC
 * @param includeDrafts czy uwzględniać szkice (tylko dla zespołu i administracji)
 * @param onlyBlocked czy szukać tylko zablokowanych (jak wyżej); bez tego są pomijane
 * @param excludedOrganizations identyfikatory pomijanych organizacji
 * @param excludedIncidents identyfikatory pomijanych incydentów
 */
public record IncidentQuery(
    String text,
    Severity severity,
    IncidentStatus status,
    String organizationSlug,
    String groupSlug,
    String projectSlug,
    String categorySlug,
    Instant detectedFrom,
    Instant detectedTo,
    String ioc,
    DetailsScope detailsScope,
    boolean includeDrafts,
    boolean onlyBlocked,
    Set<Long> excludedOrganizations,
    Set<Long> excludedIncidents) {

  /** Zapytanie bez filtrów: wszystkie incydenty widoczne publicznie. */
  public static IncidentQuery publicIncidents() {
    return builder().build();
  }

  public static Builder builder() {
    return new Builder();
  }

  /** Budowniczy kryteriów wyszukiwania. */
  public static final class Builder {
    private String text;
    private Severity severity;
    private IncidentStatus status;
    private String organizationSlug;
    private String groupSlug;
    private String projectSlug;
    private String categorySlug;
    private Instant detectedFrom;
    private Instant detectedTo;
    private String ioc;
    private DetailsScope detailsScope = DetailsScope.PUBLIC;
    private boolean includeDrafts;
    private boolean onlyBlocked;
    private Set<Long> excludedOrganizations = Set.of();
    private Set<Long> excludedIncidents = Set.of();

    private Builder() {}

    public Builder text(String text) {
      this.text = text;
      return this;
    }

    public Builder severity(Severity severity) {
      this.severity = severity;
      return this;
    }

    public Builder status(IncidentStatus status) {
      this.status = status;
      return this;
    }

    public Builder organization(String organizationSlug) {
      this.organizationSlug = organizationSlug;
      return this;
    }

    public Builder group(String groupSlug) {
      this.groupSlug = groupSlug;
      return this;
    }

    public Builder project(String projectSlug) {
      this.projectSlug = projectSlug;
      return this;
    }

    public Builder category(String categorySlug) {
      this.categorySlug = categorySlug;
      return this;
    }

    public Builder detectedBetween(Instant from, Instant to) {
      this.detectedFrom = from;
      this.detectedTo = to;
      return this;
    }

    /**
     * Szuka po wskaźniku kompromitacji. IoC należy do szczegółów, więc incydent z ukrytymi
     * szczegółami pasuje tylko w zakresie oglądającego.
     */
    public Builder ioc(String ioc, DetailsScope detailsScope) {
      this.ioc = ioc;
      this.detailsScope = detailsScope;
      return this;
    }

    public Builder includeDrafts(boolean includeDrafts) {
      this.includeDrafts = includeDrafts;
      return this;
    }

    public Builder onlyBlocked(boolean onlyBlocked) {
      this.onlyBlocked = onlyBlocked;
      return this;
    }

    /** Pomija incydenty wskazanych organizacji i wskazane incydenty. */
    public Builder excluding(Set<Long> organizations, Set<Long> incidents) {
      this.excludedOrganizations = Set.copyOf(organizations);
      this.excludedIncidents = Set.copyOf(incidents);
      return this;
    }

    public IncidentQuery build() {
      return new IncidentQuery(
          text,
          severity,
          status,
          organizationSlug,
          groupSlug,
          projectSlug,
          categorySlug,
          detectedFrom,
          detectedTo,
          ioc,
          detailsScope,
          includeDrafts,
          onlyBlocked,
          excludedOrganizations,
          excludedIncidents);
    }
  }
}
