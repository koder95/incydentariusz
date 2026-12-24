package pl.koder95.incydentariusz.incident;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * Treść incydentu zapisana w rewizji. Nazwy podmiotów i kategorii są takie jak w chwili zapisu.
 * Zapisywana jako JSON, więc nazw składowych nie wolno zmieniać.
 */
public record IncidentSnapshot(
    String title,
    String summary,
    String description,
    String impact,
    String rootCause,
    String recommendations,
    Severity severity,
    IncidentStatus status,
    Named project,
    List<Named> categories,
    List<Named> affected,
    Instant detectedAt,
    Instant occurredAt,
    boolean detailsHidden,
    List<LeakedData> leakedData,
    String leakedDataNote,
    Boolean detectedDateOnly,
    Boolean occurredDateOnly) {

  public IncidentSnapshot {
    // Starsze rewizje nie mają tych pól.
    leakedData = leakedData == null ? List.of() : List.copyOf(leakedData);
    detectedDateOnly = Boolean.TRUE.equals(detectedDateOnly);
    occurredDateOnly = Boolean.TRUE.equals(occurredDateOnly);
  }

  /**
   * Nazwany element treści.
   *
   * @param key stały klucz; sama zmiana nazwy nie jest zmianą incydentu
   * @param name nazwa z chwili zapisu
   */
  public record Named(String key, String name) {}

  static IncidentSnapshot of(Incident i) {
    return new IncidentSnapshot(
        i.getTitle(),
        lines(i.getSummary()),
        lines(i.getDescriptionMd()),
        lines(i.getImpact()),
        lines(i.getRootCause()),
        lines(i.getRecommendations()),
        i.getSeverity(),
        i.getStatus(),
        i.getProject() == null
            ? null
            : new Named(i.getProject().getId().toString(), i.getProject().getName()),
        i.getCategories().stream()
            .map(c -> new Named(c.getId().toString(), c.getName()))
            .sorted(Comparator.comparing(Named::name))
            .toList(),
        i.getAffected().stream()
            .map(a -> new Named(a.party().key(), a.getName()))
            .sorted(Comparator.comparing(Named::name))
            .toList(),
        minutes(i.getDetectedAt()),
        minutes(i.getOccurredAt()),
        i.isDetailsHidden(),
        i.getLeakedData().stream().sorted().toList(),
        lines(i.getLeakedDataNote()),
        i.isDetectedDateOnly(),
        i.isOccurredDateOnly());
  }

  /** Ta sama treść bez wskazanych pól. */
  IncidentSnapshot without(Set<ErasableField> fields) {
    return new IncidentSnapshot(
        fields.contains(ErasableField.TITLE) ? ErasableField.ERASED_TITLE : title,
        fields.contains(ErasableField.SUMMARY) ? null : summary,
        fields.contains(ErasableField.DESCRIPTION) ? null : description,
        fields.contains(ErasableField.IMPACT) ? null : impact,
        fields.contains(ErasableField.ROOT_CAUSE) ? null : rootCause,
        fields.contains(ErasableField.RECOMMENDATIONS) ? null : recommendations,
        severity,
        status,
        project,
        categories,
        affected,
        detectedAt,
        occurredAt,
        detailsHidden,
        leakedData,
        fields.contains(ErasableField.LEAKED_DATA_NOTE) ? null : leakedDataNote,
        detectedDateOnly,
        occurredDateOnly);
  }

  /** Pola różniące się od wcześniejszej treści. */
  Set<RevisionField> changesSince(IncidentSnapshot before) {
    Set<RevisionField> changed = EnumSet.noneOf(RevisionField.class);
    for (RevisionField field : RevisionField.values()) {
      Function<IncidentSnapshot, Object> value = comparable(field);
      if (!Objects.equals(value.apply(before), value.apply(this))) {
        changed.add(field);
      }
    }
    return changed;
  }

  private static Function<IncidentSnapshot, Object> comparable(RevisionField field) {
    return switch (field) {
      case TITLE -> IncidentSnapshot::title;
      case SUMMARY -> IncidentSnapshot::summary;
      case DESCRIPTION -> IncidentSnapshot::description;
      case IMPACT -> IncidentSnapshot::impact;
      case ROOT_CAUSE -> IncidentSnapshot::rootCause;
      case RECOMMENDATIONS -> IncidentSnapshot::recommendations;
      case SEVERITY -> IncidentSnapshot::severity;
      case STATUS -> IncidentSnapshot::status;
      case PROJECT -> s -> s.project() == null ? null : s.project().key();
      case CATEGORIES -> s -> keys(s.categories());
      case LEAKED_DATA -> s -> Arrays.asList(s.leakedData(), s.leakedDataNote());
      case AFFECTED -> s -> keys(s.affected());
      case DETECTED_AT -> s -> Arrays.asList(s.detectedAt(), s.detectedDateOnly());
      case OCCURRED_AT -> s -> Arrays.asList(s.occurredAt(), s.occurredDateOnly());
      case VISIBILITY -> IncidentSnapshot::detailsHidden;
    };
  }

  private static Set<String> keys(List<Named> items) {
    return items.stream().map(Named::key).collect(java.util.stream.Collectors.toSet());
  }

  private static String lines(String text) {
    return text == null ? null : text.replace("\r\n", "\n");
  }

  /** Dokładność formularza. Baza zaokrągla ułamki sekund, co wyglądałoby jak zmiana. */
  private static Instant minutes(Instant instant) {
    return instant == null ? null : instant.truncatedTo(ChronoUnit.MINUTES);
  }
}
