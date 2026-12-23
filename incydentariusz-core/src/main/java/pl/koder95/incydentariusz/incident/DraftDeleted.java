package pl.koder95.incydentariusz.incident;

/**
 * Zdarzenie przed usunięciem szkicu, w tej samej transakcji. Pozwala usunąć dane spoza bazy.
 *
 * @param incidentId wewnętrzny identyfikator szkicu
 */
public record DraftDeleted(long incidentId) {}
