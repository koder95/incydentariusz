package pl.koder95.incydentariusz.moderation;

import java.util.LinkedHashSet;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.LegalProperties;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.mail.MailOutbox;
import pl.koder95.incydentariusz.organization.MemberRole;
import pl.koder95.incydentariusz.organization.Membership;
import pl.koder95.incydentariusz.organization.MembershipRepository;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.user.AppUser;

/** Wiadomości o zgłoszeniach treści i decyzjach administracji. */
@Component
@Transactional(propagation = Propagation.MANDATORY)
class ModerationMails {

  private final MailOutbox outbox;
  private final MembershipRepository memberships;
  private final IncydentariuszProperties properties;
  private final LegalProperties legal;

  ModerationMails(
      MailOutbox outbox,
      MembershipRepository memberships,
      IncydentariuszProperties properties,
      LegalProperties legal) {
    this.outbox = outbox;
    this.memberships = memberships;
    this.properties = properties;
    this.legal = legal;
  }

  /** Potwierdzenie przyjęcia. Bez treści zgłoszenia, bo adres mógł podać ktoś obcy. */
  void received(String email, long number) {
    outbox.enqueue(
        email,
        "Przyjęto zgłoszenie treści nr " + number,
        """
        Dzień dobry,

        przyjęliśmy zgłoszenie treści nr %d w serwisie %s. Rozpatrzy je człowiek, a decyzję z \
        uzasadnieniem wyślemy na ten adres.

        Jeśli to pomyłka i nic nie zostało przez Ciebie zgłoszone, napisz: %s
        """
            .formatted(number, properties.baseUrl(), contact()),
        null);
  }

  /** Decyzja dla osoby zgłaszającej. */
  void decided(
      String email, long number, String path, ReportDecision decision, String justification) {
    outbox.enqueue(
        email,
        "Decyzja w sprawie zgłoszenia nr " + number,
        """
        Dzień dobry,

        rozpatrzyliśmy zgłoszenie treści nr %d (%s).

        %s

        Uzasadnienie:
        %s

        %s
        """
            .formatted(
                number, properties.baseUrl() + path, decision.message(), justification, appeal()),
        null);
  }

  /** Decyzja dla osób odpowiedzialnych za incydent: zarządców organizacji i autora. */
  void team(Incident incident, String what, String justification) {
    team(
        incident.getOwnerOrganization(),
        incident.getAuthor(),
        "incydentu " + incident.getPublicId(),
        "/incidents/" + incident.getPublicId(),
        what,
        justification);
  }

  /** Decyzja dla zarządców organizacji. */
  void team(Organization organization, String path, String what, String justification) {
    team(
        organization,
        null,
        "treści organizacji " + organization.getName(),
        path,
        what,
        justification);
  }

  private void team(
      Organization organization,
      AppUser author,
      String subject,
      String path,
      String what,
      String justification) {
    Set<String> recipients = new LinkedHashSet<>();
    memberships.findByOrganizationIdOrderByUserDisplayNameAsc(organization.getId()).stream()
        .filter(m -> m.getRole() == MemberRole.MANAGER)
        .map(Membership::getUser)
        .filter(ModerationMails::reachable)
        .forEach(u -> recipients.add(u.getEmail()));
    if (author != null && reachable(author)) {
      recipients.add(author.getEmail());
    }
    String body =
        """
        Dzień dobry,

        administracja serwisu podjęła decyzję w sprawie %s (%s).

        %s

        Uzasadnienie:
        %s

        Decyzję podjął człowiek, na podstawie regulaminu (%s/terms) albo przepisów wskazanych w \
        uzasadnieniu.

        %s
        """
            .formatted(
                subject,
                properties.baseUrl() + path,
                what,
                justification,
                properties.baseUrl(),
                appeal());
    recipients.forEach(email -> outbox.enqueue(email, "Decyzja w sprawie " + subject, body, null));
  }

  private static boolean reachable(AppUser user) {
    return user.isEnabled() && user.isEmailVerified() && !user.isDeleted();
  }

  private String appeal() {
    return """
    Jeśli się nie zgadzasz, odwołaj się w ciągu 6 miesięcy: %s. Możesz też pójść do sądu albo \
    złożyć skargę do koordynatora ds. usług cyfrowych, czyli Prezesa Urzędu Komunikacji \
    Elektronicznej (uke.gov.pl).\
    """
        .formatted(contact());
  }

  private String contact() {
    return legal.email().isEmpty() ? properties.baseUrl() + "/contact" : legal.email();
  }
}
