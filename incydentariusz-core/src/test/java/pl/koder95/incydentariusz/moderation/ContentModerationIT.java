package pl.koder95.incydentariusz.moderation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Testcontainers;
import pl.koder95.incydentariusz.PostgresTestcontainersConfiguration;
import pl.koder95.incydentariusz.TestData;
import pl.koder95.incydentariusz.access.AccessPolicy;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.incident.ErasableField;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentDetails;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.incident.IncidentQuery;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.incident.IncidentStatistics;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.mail.OutboxEmail;
import pl.koder95.incydentariusz.mail.OutboxEmailRepository;
import pl.koder95.incydentariusz.notification.NotificationService;
import pl.koder95.incydentariusz.organization.MemberRole;
import pl.koder95.incydentariusz.organization.MembershipService;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.subscription.SubscriptionService;
import pl.koder95.incydentariusz.subscription.SubscriptionTarget;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;
import pl.koder95.incydentariusz.user.Role;

/** Zgłoszenia treści, blokada incydentu i usuwanie treści (R-LAW-6, R-LAW-7). */
@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class ContentModerationIT {

  private static final String WHY = "Wpis zawiera dane osobowe bez podstawy (pkt 4 regulaminu).";

  @Autowired ContentModeration moderation;
  @Autowired ContentReportService reports;
  @Autowired IncidentService incidents;
  @Autowired IncidentStatistics statistics;
  @Autowired NotificationService notifications;
  @Autowired SubscriptionService subscriptions;
  @Autowired OrganizationService organizations;
  @Autowired MembershipService members;
  @Autowired AccessPolicy access;
  @Autowired AppUserRepository users;
  @Autowired OutboxEmailRepository outbox;
  @Autowired JdbcClient jdbc;

  @MockitoBean JavaMailSender mailSender;

  AppUser manager;
  AppUser author;
  AppUser outsider;
  AppUser admin;
  Organization org;

  @BeforeEach
  void setUp() {
    when(mailSender.createMimeMessage()).thenAnswer(i -> new MimeMessage((Session) null));
    manager = verified(Role.READER);
    author = verified(Role.READER);
    outsider = verified(Role.READER);
    admin = verified(Role.ADMIN);
    org = organizations.create(TestData.uniqueSlug(), "Organizacja", manager);
    organizations.createGroup(org.getSlug(), "web", "Web", null);
    members.add(org.getSlug(), author.getEmail(), MemberRole.ANALYST);
  }

  @Test
  void blockedIncidentDisappearsForEveryoneOutsideTheTeam() {
    for (AppUser user : List.of(outsider, author)) {
      subscriptions.follow(user, SubscriptionTarget.ORGANIZATION, org.getId());
    }
    IncidentId id = published("Zablokowany tytuł");
    assertThat(search(IncidentQuery.builder())).hasSize(1);
    assertThat(notifications.unreadCount(outsider)).isEqualTo(1);

    moderation.block(id, WHY);

    Incident blocked = incidents.get(id);
    assertThat(access.canView(null, blocked)).isFalse();
    assertThat(access.canView(outsider, blocked)).isFalse();
    assertThat(access.canSeeDetails(outsider, blocked)).isFalse();
    assertThat(access.canView(author, blocked)).isTrue();
    assertThat(access.canView(admin, blocked)).isTrue();
    assertThat(blocked.getBlockReason()).isEqualTo(WHY);
    assertThat(search(IncidentQuery.builder())).isEmpty();
    assertThat(search(IncidentQuery.builder().text("Zablokowany"))).isEmpty();
    assertThat(search(IncidentQuery.builder().text(id.format()))).isEmpty();
    assertThat(search(IncidentQuery.builder().onlyBlocked(true))).hasSize(1);
    assertThat(statistics.perOrganization()).doesNotContainKey(org.getId());
    assertThat(statistics.perGroup(org)).isEmpty();
    // Dawne powiadomienie ma tytuł w treści, więc też znika; następnych nie ma.
    assertThat(notifications.unreadCount(outsider)).isZero();
    incidents.changeStatus(id, IncidentStatus.REJECTED, author);
    assertThat(notifications.unreadCount(outsider)).isZero();

    assertThatThrownBy(() -> moderation.block(id, WHY)).isInstanceOf(RuleViolationException.class);
    moderation.unblock(id, "Odwołanie jest zasadne.");
    assertThat(access.canView(null, incidents.get(id))).isTrue();
    assertThat(search(IncidentQuery.builder())).hasSize(1);
    // Decyzje dostają zarządca i autor, z pouczeniem; osoba spoza zespołu nie.
    for (AppUser recipient : List.of(manager, author)) {
      assertThat(mails(recipient.getEmail()))
          .hasSize(2)
          .first()
          .asString()
          .contains(WHY, id.format(), "sądu", "Prezesa Urzędu Komunikacji Elektronicznej")
          .doesNotContain("Zablokowany tytuł");
    }
    assertThat(mails(outsider.getEmail())).isEmpty();
  }

  @Test
  void draftCannotBeBlockedAndDecisionNeedsJustification() {
    IncidentId draft = draft("Szkic");
    assertThatThrownBy(() -> moderation.block(draft, WHY))
        .isInstanceOf(RuleViolationException.class);
    IncidentId id = published("Bez powodu");
    assertThatThrownBy(() -> moderation.block(id, "  bo tak "))
        .isInstanceOf(RuleViolationException.class);
    assertThat(incidents.get(id).isBlocked()).isFalse();
  }

  @Test
  void erasedTextIsGoneFromIncidentAndWholeHistory() {
    IncidentId id = published("Tytuł");
    String secret = "Kowalski-" + TestData.uniqueSlug();
    incidents.update(id, details("Tytuł " + secret, "Opis " + secret), false, author);
    incidents.update(id, details("Tytuł", "Opis bez danych"), false, author);
    assertThat(rowsWith(secret)).isEqualTo(1);

    assertThatThrownBy(() -> moderation.erase(id, Set.of(), WHY, admin))
        .isInstanceOf(RuleViolationException.class);
    moderation.erase(id, Set.of(ErasableField.TITLE, ErasableField.DESCRIPTION), WHY, admin);

    Incident erased = incidents.get(id);
    assertThat(erased.getTitle()).isEqualTo("[treść usunięta]");
    assertThat(erased.getDescriptionMd()).isNull();
    assertThat(erased.getSummary()).isEqualTo("Podsumowanie");
    assertThat(rowsWith(secret)).isZero();
    assertThat(
            jdbc.sql(
                    "select r.kind || ' ' || r.changed_fields from incident_revision r"
                        + " join incident i on i.id = r.incident_id where i.public_id = ?"
                        + " order by r.number desc limit 1")
                .param(id.format())
                .query(String.class)
                .single())
        .startsWith("ERASED ")
        .contains("TITLE", "DESCRIPTION");
    // Zwykła zmiana po usunięciu zapisuje się dalej jako następna rewizja.
    incidents.update(id, details("Nowy tytuł", null), false, author);
    assertThat(incidents.get(id).getTitle()).isEqualTo("Nowy tytuł");
  }

  @Test
  void reportEndsWithDecisionForBothSidesWithoutNamingTheReporter() {
    IncidentId id = published("Zgłoszony");
    String email = TestData.uniqueSlug() + "@zglaszajacy.test";
    long number = reports.submit(form("/incidents/" + id.format(), email), null);
    assertThat(mails(email)).hasSize(1).first().asString().doesNotContain("Zgłoszony");
    assertThat(find(number).incident()).isEqualTo(id.format());
    assertThat(find(number).organization()).isEqualTo(org.getSlug());

    reports.decide(number, ReportDecision.BLOCKED, WHY);

    assertThat(incidents.get(id).isBlocked()).isTrue();
    assertThat(mails(email))
        .hasSize(2)
        .last()
        .asString()
        .contains(WHY, "Zablokowaliśmy", "sądu", "/contact");
    assertThat(mails(manager.getEmail()))
        .hasSize(1)
        .first()
        .asString()
        .contains(WHY)
        .doesNotContain(email, "Jan Zgłaszający");
    assertThat(find(number).decision()).isEqualTo(ReportDecision.BLOCKED);
    assertThatThrownBy(() -> reports.decide(number, ReportDecision.DISMISSED, WHY))
        .isInstanceOf(RuleViolationException.class);
  }

  @Test
  void rejectedReportChangesNothing() {
    IncidentId id = published("Bez zmian");
    String email = TestData.uniqueSlug() + "@zglaszajacy.test";
    long number = reports.submit(form(id.format(), email), outsider);
    reports.decide(number, ReportDecision.DISMISSED, WHY);
    assertThat(incidents.get(id).isBlocked()).isFalse();
    assertThat(mails(manager.getEmail())).isEmpty();
    assertThat(mails(email)).hasSize(2);
  }

  @Test
  void reportOutsideTheServiceOrWithoutRequiredDataIsRefused() {
    for (String address :
        List.of("", "https://zly.example/x", "//zly.example", "/a b", "javascript:alert(1)")) {
      assertThatThrownBy(() -> reports.submit(form(address, "a@example.test"), null))
          .as(address)
          .isInstanceOf(RuleViolationException.class);
    }
    assertThatThrownBy(() -> reports.submit(form("/orgs/acme", ""), null))
        .isInstanceOf(RuleViolationException.class);
    // Wyjątek z DSA: takie zgłoszenie może być anonimowe.
    long anonymous =
        reports.submit(
            new ContentReportService.Submission(
                "/orgs/" + org.getSlug(),
                ReportReason.CHILD_ABUSE,
                "Uzasadnienie dłuższe niż dwadzieścia znaków",
                "",
                "",
                true),
            null);
    assertThat(find(anonymous).reporterEmail()).isNull();
    assertThat(find(anonymous).organization()).isEqualTo(org.getSlug());
    // Blokuje się tylko incydenty.
    assertThatThrownBy(() -> reports.decide(anonymous, ReportDecision.BLOCKED, WHY))
        .isInstanceOf(RuleViolationException.class);
    reports.decide(anonymous, ReportDecision.ACTED, WHY);
    assertThat(mails(manager.getEmail())).hasSize(1);
  }

  private ContentReport find(long number) {
    return reports.list().stream().filter(r -> r.id() == number).findFirst().orElseThrow();
  }

  private static ContentReportService.Submission form(String address, String email) {
    return new ContentReportService.Submission(
        address,
        ReportReason.PERSONAL_DATA,
        "W opisie jest moje nazwisko i telefon.",
        "Jan Zgłaszający",
        email,
        true);
  }

  private List<Incident> search(IncidentQuery.Builder query) {
    return incidents
        .search(query.organization(org.getSlug()).build(), PageRequest.of(0, 10))
        .getContent();
  }

  private int rowsWith(String text) {
    return jdbc.sql(
            """
            select (select count(*) from incident where title like :t or description_md like :t)
              + (select count(*) from incident_revision where snapshot like :t)
            """)
        .param("t", "%" + text + "%")
        .query(Integer.class)
        .single();
  }

  private List<String> mails(String recipient) {
    List<String> texts = new ArrayList<>();
    for (OutboxEmail mail : outbox.findByRecipientOrderByIdAsc(recipient)) {
      texts.add(mail.getSubject() + "\n" + mail.getBody());
    }
    return texts;
  }

  private IncidentId published(String title) {
    IncidentId id = draft(title);
    incidents.changeStatus(id, IncidentStatus.PUBLISHED, author);
    return id;
  }

  private IncidentId draft(String title) {
    return incidents.create(org.getSlug(), "web", details(title, "Opis"), author).getIncidentId();
  }

  private static IncidentDetails details(String title, String description) {
    return new IncidentDetails(
        title,
        "Podsumowanie",
        description,
        Severity.HIGH,
        null,
        Instant.parse("2026-12-01T10:00:00Z"),
        null,
        Set.of());
  }

  private AppUser verified(Role role) {
    AppUser user = TestData.user(users, role);
    user.verifyEmail(Instant.now());
    return users.save(user);
  }
}
