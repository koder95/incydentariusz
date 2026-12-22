package pl.koder95.incydentariusz.incident;

/**
 * Rewizja z treścią. Tylko dla zespołu organizacji.
 *
 * @param entry dane rewizji
 * @param content treść po zmianie
 * @param previous treść poprzedniej rewizji; {@code null} dla pierwszej
 * @param last czy to najnowsza rewizja
 */
public record Revision(
    RevisionEntry entry, IncidentSnapshot content, IncidentSnapshot previous, boolean last) {}
