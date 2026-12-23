package pl.koder95.incydentariusz.organization;

/**
 * Zdarzenie po zmianie roli albo usunięciu osoby z zespołu, w tej samej transakcji.
 *
 * @param role nowa rola; {@code null} oznacza usunięcie z zespołu
 */
public record MembershipChanged(long organizationId, long userId, MemberRole role) {}
