package pl.koder95.incydentariusz.incident;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

/**
 * Pozycja historii zmian, bez treści.
 *
 * @param number numer rewizji, od 1
 * @param kind pochodzenie
 * @param changed zmienione pola
 * @param status status po zmianie
 * @param detailsHidden czy po zmianie szczegóły były ukryte
 * @param author osoba, która zapisała zmianę; {@code null} dla systemu albo usuniętego konta
 * @param at chwila zapisu
 */
public record RevisionEntry(
    int number,
    RevisionKind kind,
    List<RevisionField> changed,
    IncidentStatus status,
    boolean detailsHidden,
    String author,
    Instant at) {

  /** Konstruktor dla zapytania, z polami w postaci zapisanej w bazie. */
  public RevisionEntry(
      int number,
      RevisionKind kind,
      String changed,
      IncidentStatus status,
      boolean detailsHidden,
      String author,
      Instant at) {
    this(number, kind, fields(changed), status, detailsHidden, author, at);
  }

  private static List<RevisionField> fields(String changed) {
    return changed.isEmpty()
        ? List.of()
        : Arrays.stream(changed.split(",")).map(RevisionField::valueOf).toList();
  }
}
