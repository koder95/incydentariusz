package pl.koder95.incydentariusz.incident;

/**
 * Zdarzenie po dodaniu wpisu osi czasu.
 *
 * @param incidentId wewnętrzny identyfikator incydentu
 * @param actorId konto dodające wpis; {@code null} dla wpisu systemowego
 */
public record TimelineEntryAdded(long incidentId, Long actorId) {}
