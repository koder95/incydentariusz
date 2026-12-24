package pl.koder95.incydentariusz.moderation;

import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.incident.ErasableField;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.user.AppUser;

/**
 * Decyzje administracji o treści incydentu (R-LAW-7). O każdej dowiadują się zarządcy organizacji i
 * autor, razem z uzasadnieniem i pouczeniem o odwołaniu.
 */
@Service
@Transactional
public class ContentModeration {

  /** Najdłuższe uzasadnienie decyzji. */
  public static final int MAX_JUSTIFICATION = 2000;

  private static final int MIN_JUSTIFICATION = 10;

  private final IncidentService incidents;
  private final ModerationMails mails;
  private final JdbcClient jdbc;

  ContentModeration(IncidentService incidents, ModerationMails mails, JdbcClient jdbc) {
    this.incidents = incidents;
    this.mails = mails;
    this.jdbc = jdbc;
  }

  /** Blokuje incydent: znika dla wszystkich poza zespołem organizacji. */
  public void block(IncidentId id, String justification) {
    String reason = justification(justification);
    Incident incident = incidents.block(id, reason);
    forgetOutsideTeam(incident);
    mails.team(
        incident,
        "Incydent został zablokowany: widzi go tylko zespół organizacji i administracja.",
        reason);
  }

  /** Zdejmuje blokadę. */
  public void unblock(IncidentId id, String justification) {
    String reason = justification(justification);
    mails.team(
        incidents.unblock(id), "Blokada została zdjęta: incydent znów jest publiczny.", reason);
  }

  /** Usuwa treść pól z incydentu i z jego historii. */
  public void erase(IncidentId id, Set<ErasableField> fields, String justification, AppUser actor) {
    String reason = justification(justification);
    Incident incident = incidents.erase(id, fields, actor);
    mails.team(
        incident,
        "Usunięto treść pól, także z historii zmian: "
            + fields.stream()
                .sorted()
                .map(f -> f.label().toLowerCase(java.util.Locale.ROOT))
                .collect(Collectors.joining(", "))
            + ".",
        reason);
  }

  /**
   * Powiadomienia i niewysłane e-maile zawierają tytuł, więc osoby spoza zespołu nie mogą ich już
   * dostać.
   */
  private void forgetOutsideTeam(Incident incident) {
    String outsiders =
        """
        select u.id from app_user u where u.role <> 'ADMIN' and not exists (
          select 1 from organization_member m
          where m.user_id = u.id and m.organization_id = :organization)
        """;
    jdbc.sql(
            """
            delete from outbox_email where status = 'PENDING' and body like :mention
              and recipient in (select email from app_user where id in (%s))
            """
                .formatted(outsiders))
        .param("mention", "%/incidents/" + incident.getPublicId() + "%")
        .param("organization", incident.getOwnerOrganization().getId())
        .update();
    jdbc.sql("delete from notification where incident_id = :id and user_id in (" + outsiders + ")")
        .param("id", incident.getId())
        .param("organization", incident.getOwnerOrganization().getId())
        .update();
  }

  static String justification(String text) {
    String clean = text == null ? "" : text.strip();
    if (clean.length() < MIN_JUSTIFICATION || clean.length() > MAX_JUSTIFICATION) {
      throw new RuleViolationException(
          "Uzasadnienie musi mieć od %d do %d znaków."
              .formatted(MIN_JUSTIFICATION, MAX_JUSTIFICATION));
    }
    return clean;
  }
}
