package pl.koder95.incydentariusz.moderation;

import java.time.Instant;

/**
 * Zgłoszenie treści widziane przez administrację.
 *
 * @param path adres zgłoszonej strony w tym serwisie
 * @param incident identyfikator incydentu, którego dotyczy; {@code null}, gdy to inna strona
 * @param incidentPublic czy incydent jest opublikowany i niezablokowany
 * @param organization slug organizacji, której dotyczy, albo {@code null}
 * @param decision {@code null}, dopóki zgłoszenie czeka
 */
public record ContentReport(
    long id,
    String path,
    String incident,
    boolean incidentPublic,
    String organization,
    ReportReason reason,
    String explanation,
    String reporterName,
    String reporterEmail,
    Instant createdAt,
    ReportDecision decision,
    String justification,
    Instant decidedAt) {}
