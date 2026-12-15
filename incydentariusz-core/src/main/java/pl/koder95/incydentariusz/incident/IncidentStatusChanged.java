package pl.koder95.incydentariusz.incident;

/**
 * Zdarzenie po zmianie statusu incydentu (w tym publikacji szkicu). Słuchacze, którzy mają skutki
 * poza transakcją (powiadomienia, e-maile), obsługują je dopiero po jej zatwierdzeniu.
 *
 * @param incidentId wewnętrzny identyfikator incydentu
 * @param previous status sprzed zmiany
 * @param current status po zmianie
 * @param actorId konto, które zmieniło status; {@code null} dla zmian systemowych
 */
public record IncidentStatusChanged(
    long incidentId, IncidentStatus previous, IncidentStatus current, Long actorId) {

  /** Czy zmiana jest publikacją szkicu. */
  public boolean isPublication() {
    return previous == IncidentStatus.DRAFT && current == IncidentStatus.PUBLISHED;
  }
}
