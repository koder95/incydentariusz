package pl.koder95.incydentariusz.incident;

import java.time.Instant;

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
 * @param includeDrafts czy uwzględniać szkice (tylko dla analityków)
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
    boolean includeDrafts) {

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
    private boolean includeDrafts;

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

    public Builder includeDrafts(boolean includeDrafts) {
      this.includeDrafts = includeDrafts;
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
          includeDrafts);
    }
  }
}
