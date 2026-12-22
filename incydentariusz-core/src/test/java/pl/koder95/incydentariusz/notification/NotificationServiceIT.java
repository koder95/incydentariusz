package pl.koder95.incydentariusz.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static pl.koder95.incydentariusz.TestData.uniqueSlug;

import jakarta.mail.Message;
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
import org.springframework.data.domain.Pageable;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.IllegalTransactionStateException;
import org.testcontainers.junit.jupiter.Testcontainers;
import pl.koder95.incydentariusz.PostgresTestcontainersConfiguration;
import pl.koder95.incydentariusz.TestData;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.incident.DiagnosisService;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentDetails;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.incident.TimelineEntryType;
import pl.koder95.incydentariusz.mail.OutboxEmail;
import pl.koder95.incydentariusz.mail.OutboxEmailRepository;
import pl.koder95.incydentariusz.mail.OutboxSender;
import pl.koder95.incydentariusz.organization.MemberRole;
import pl.koder95.incydentariusz.organization.MembershipService;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.subscription.NotificationChannel;
import pl.koder95.incydentariusz.subscription.Subscription;
import pl.koder95.incydentariusz.subscription.SubscriptionService;
import pl.koder95.incydentariusz.subscription.SubscriptionTarget;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;
import pl.koder95.incydentariusz.user.Role;
import pl.koder95.incydentariusz.vulnerability.RemediationService;
import pl.koder95.incydentariusz.vulnerability.RemediationStatus;

/**
 * Przepływ publikacja → powiadomienia → kolejka e-maili. Test nie jest transakcyjny, bo
 * powiadomienia powstają dopiero po zatwierdzeniu transakcji zmiany statusu.
 */
@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class NotificationServiceIT {

  @Autowired OrganizationService organizations;
  @Autowired IncidentService incidents;
  @Autowired RemediationService remediation;
  @Autowired DiagnosisService diagnosis;
  @Autowired MembershipService memberships;
  @Autowired SubscriptionService subscriptions;
  @Autowired NotificationService notifications;
  @Autowired OutboxEmailRepository outbox;
  @Autowired OutboxSender sender;
  @Autowired AppUserRepository users;

  @MockitoBean JavaMailSender mailSender;

  String org;
  AppUser analyst;
  AppUser reader;

  @BeforeEach
  void setUp() {
    analyst = verified(TestData.user(users, Role.READER));
    reader = verified(TestData.user(users, Role.READER));
    org = uniqueSlug();
    organizations.create(org, "Organizacja powiadomień", analyst);
    organizations.createGroup(org, "web", "Aplikacje webowe", null);
    organizations.createGroup(org, "ops", "Operacje", null);
    organizations.createProject(org, "sklep", "Sklep", null);
    when(mailSender.createMimeMessage()).thenAnswer(i -> new MimeMessage((Session) null));
  }

  @Test
  void publicationNotifiesOrganizationSubscribersButNotTheActor() {
    follow(reader, SubscriptionTarget.ORGANIZATION, orgId(), NotificationChannel.IN_APP);
    follow(analyst, SubscriptionTarget.ORGANIZATION, orgId(), NotificationChannel.IN_APP);

    Incident incident = publish("web", null, Severity.HIGH);

    List<Notification> inbox = inbox(reader);
    assertThat(inbox).hasSize(1);
    assertThat(inbox.getFirst().getEventType()).isEqualTo(NotificationEvent.PUBLISHED);
    assertThat(inbox.getFirst().getIncident().getPublicId()).isEqualTo(incident.getPublicId());
    assertThat(notifications.unreadCount(reader)).isEqualTo(1);
    assertThat(inbox(analyst)).isEmpty();
    assertThat(outbox.findByRecipientOrderByIdAsc(reader.getEmail())).isEmpty();
  }

  @Test
  void draftsDoNotNotifyAndStatusChangesDo() {
    follow(reader, SubscriptionTarget.INCIDENT_GROUP, groupId("ops"), NotificationChannel.IN_APP);
    Incident draft = incidents.create(org, "ops", details("Szkic", null, Severity.LOW), analyst);
    assertThat(inbox(reader)).isEmpty();

    IncidentId id = IncidentId.parse(draft.getPublicId());
    incidents.changeStatus(id, IncidentStatus.PUBLISHED, analyst);
    remediation.link(id, "CWE-20", RemediationStatus.SUSPECTED, null, null, null);
    incidents.changeStatus(id, IncidentStatus.INVESTIGATING, analyst);

    assertThat(inbox(reader))
        .extracting(Notification::getEventType, Notification::getStatus)
        .containsExactly(
            tuple(NotificationEvent.STATUS_CHANGED, IncidentStatus.INVESTIGATING),
            tuple(NotificationEvent.PUBLISHED, IncidentStatus.PUBLISHED));
  }

  @Test
  void severityThresholdFiltersNotifications() {
    Subscription s =
        follow(reader, SubscriptionTarget.ORGANIZATION, orgId(), NotificationChannel.IN_APP);
    subscriptions.configure(reader, s.getId(), Severity.HIGH, NotificationChannel.IN_APP);

    publish("web", null, Severity.MEDIUM);
    assertThat(inbox(reader)).isEmpty();

    publish("web", null, Severity.CRITICAL);
    assertThat(inbox(reader)).hasSize(1);
  }

  @Test
  void severalMatchingSubscriptionsGiveOneNotificationWithStrongestChannel() {
    follow(reader, SubscriptionTarget.ORGANIZATION, orgId(), NotificationChannel.IN_APP);
    follow(reader, SubscriptionTarget.PROJECT, projectId(), NotificationChannel.EMAIL_INSTANT);
    follow(
        reader,
        SubscriptionTarget.INCIDENT_GROUP,
        groupId("web"),
        NotificationChannel.EMAIL_DIGEST);

    Incident incident = publish("web", "sklep", Severity.HIGH);

    List<Notification> inbox = inbox(reader);
    assertThat(inbox).hasSize(1);
    assertThat(inbox.getFirst().getChannel()).isEqualTo(NotificationChannel.EMAIL_INSTANT);
    List<OutboxEmail> mails = outbox.findByRecipientOrderByIdAsc(reader.getEmail());
    assertThat(mails).hasSize(1);
    OutboxEmail mail = mails.getFirst();
    assertThat(mail.getSubject()).contains(incident.getPublicId()).contains("Wysoki");
    assertThat(mail.getBody())
        .contains("/incidents/" + incident.getPublicId())
        .contains("Sklep")
        .doesNotContain("Opis tajny");
    assertThat(mail.getUnsubscribeUrl()).contains("/unsubscribe?token=");
  }

  @Test
  void hiddenDetailsNeverReachTheEmail() {
    follow(reader, SubscriptionTarget.ORGANIZATION, orgId(), NotificationChannel.EMAIL_INSTANT);
    Incident draft =
        incidents.create(org, "web", details("Tytuł jawny", null, Severity.HIGH), analyst);
    IncidentId id = IncidentId.parse(draft.getPublicId());
    incidents.hideDetails(id, true);
    incidents.changeStatus(id, IncidentStatus.PUBLISHED, analyst);

    OutboxEmail mail = outbox.findByRecipientOrderByIdAsc(reader.getEmail()).getFirst();
    assertThat(mail.getBody())
        .contains("Tytuł jawny")
        .doesNotContain("Podsumowanie tajne", "Opis tajny");
  }

  @Test
  void disabledAndUnverifiedAccountsAreSkipped() {
    AppUser unverified = TestData.user(users, Role.READER);
    follow(unverified, SubscriptionTarget.ORGANIZATION, orgId(), NotificationChannel.IN_APP);
    publish("web", null, Severity.HIGH);
    assertThat(inbox(unverified)).isEmpty();
  }

  @Test
  void digestCollectsPendingNotificationsOnce() {
    follow(reader, SubscriptionTarget.ORGANIZATION, orgId(), NotificationChannel.EMAIL_DIGEST);
    publish("web", null, Severity.HIGH);
    publish("ops", null, Severity.LOW);
    assertThat(outbox.findByRecipientOrderByIdAsc(reader.getEmail())).isEmpty();

    notifications.sendDigests();
    notifications.sendDigests();

    List<OutboxEmail> mails = outbox.findByRecipientOrderByIdAsc(reader.getEmail());
    assertThat(mails).hasSize(1);
    assertThat(mails.getFirst().getSubject()).contains("(2)");
    assertThat(mails.getFirst().getBody()).contains("/unsubscribe?token=");
  }

  @Test
  void readingNotificationsIsLimitedToTheirOwner() {
    follow(reader, SubscriptionTarget.ORGANIZATION, orgId(), NotificationChannel.IN_APP);
    Incident incident = publish("web", null, Severity.HIGH);
    Notification n = inbox(reader).getFirst();

    assertThatThrownBy(() -> notifications.open(analyst, n.getId()))
        .isInstanceOf(ResourceNotFoundException.class);
    assertThat(notifications.open(reader, n.getId())).isEqualTo(incident.getPublicId());
    assertThat(notifications.unreadCount(reader)).isZero();

    publish("web", null, Severity.HIGH);
    notifications.markAllRead(reader);
    assertThat(notifications.unreadCount(reader)).isZero();
  }

  @Test
  void unsubscribeTokenRemovesOnlyThatSubscription() {
    Subscription s =
        follow(reader, SubscriptionTarget.ORGANIZATION, orgId(), NotificationChannel.EMAIL_INSTANT);
    follow(reader, SubscriptionTarget.PROJECT, projectId(), NotificationChannel.IN_APP);

    assertThat(subscriptions.unsubscribe("zly-token")).isEmpty();
    assertThat(subscriptions.unsubscribe(s.getUnsubscribeToken()))
        .hasValueSatisfying(t -> assertThat(t.name()).isEqualTo("Organizacja powiadomień"));
    assertThat(subscriptions.list(reader))
        .extracting(t -> t.subscription().getTargetType())
        .containsExactly(SubscriptionTarget.PROJECT);
  }

  @Test
  void subscriptionsCanBeChangedOnlyByTheirOwner() {
    Subscription s =
        follow(reader, SubscriptionTarget.ORGANIZATION, orgId(), NotificationChannel.IN_APP);
    assertThatThrownBy(() -> subscriptions.remove(analyst, s.getId()))
        .isInstanceOf(ResourceNotFoundException.class);
    assertThatThrownBy(() ->
            subscriptions.configure(analyst, s.getId(), null, NotificationChannel.EMAIL_INSTANT))
        .isInstanceOf(ResourceNotFoundException.class);
    subscriptions.remove(reader, s.getId());
    assertThat(subscriptions.list(reader)).isEmpty();
  }

  @Test
  void followIsIdempotentAndUsesDefaultChannel() {
    subscriptions.changeDefaultChannel(reader, NotificationChannel.EMAIL_DIGEST);
    AppUser fresh = users.findById(reader.getId()).orElseThrow();
    Subscription first = subscriptions.follow(fresh, SubscriptionTarget.ORGANIZATION, orgId());
    Subscription again = subscriptions.follow(fresh, SubscriptionTarget.ORGANIZATION, orgId());
    assertThat(again.getId()).isEqualTo(first.getId());
    assertThat(first.getChannel()).isEqualTo(NotificationChannel.EMAIL_DIGEST);
    assertThat(subscriptions.isFollowing(fresh, SubscriptionTarget.ORGANIZATION, orgId())).isTrue();
    subscriptions.unfollow(fresh, SubscriptionTarget.ORGANIZATION, orgId());
    assertThat(subscriptions.isFollowing(fresh, SubscriptionTarget.ORGANIZATION, orgId()))
        .isFalse();
  }

  @Test
  void outboxSendsWithUnsubscribeHeadersAndRetriesFailures() throws Exception {
    AppUser broken = verified(TestData.user(users, Role.READER));
    follow(reader, SubscriptionTarget.ORGANIZATION, orgId(), NotificationChannel.EMAIL_INSTANT);
    follow(broken, SubscriptionTarget.ORGANIZATION, orgId(), NotificationChannel.EMAIL_INSTANT);
    List<MimeMessage> sent = new ArrayList<>();
    doAnswer(
            i -> {
              MimeMessage message = i.getArgument(0);
              if (message
                  .getRecipients(Message.RecipientType.TO)[0]
                  .toString()
                  .equals(broken.getEmail())) {
                throw new MailSendException("Skrzynka nie istnieje");
              }
              sent.add(message);
              return null;
            })
        .when(mailSender)
        .send(any(MimeMessage.class));

    publish("web", null, Severity.HIGH);
    sender.sendDue();

    MimeMessage delivered =
        sent.stream().filter(m -> recipient(m).equals(reader.getEmail())).findFirst().orElseThrow();
    assertThat(delivered.getHeader("List-Unsubscribe")[0]).contains("/unsubscribe?token=");
    assertThat(delivered.getHeader("List-Unsubscribe-Post")[0])
        .isEqualTo("List-Unsubscribe=One-Click");
    assertThat(outbox.findByRecipientOrderByIdAsc(reader.getEmail()).getFirst().getStatus())
        .isEqualTo(OutboxEmail.Status.SENT);

    OutboxEmail failed = outbox.findByRecipientOrderByIdAsc(broken.getEmail()).getFirst();
    assertThat(failed.getStatus()).isEqualTo(OutboxEmail.Status.PENDING);
    assertThat(failed.getAttempts()).isEqualTo(1);
    assertThat(failed.getNextAttemptAt()).isAfter(Instant.now());
    assertThat(failed.getLastError()).contains("Skrzynka nie istnieje");
  }

  @Test
  void lockingOutboxRowsRequiresTransaction() {
    assertThatThrownBy(() -> outbox.lockDue(Instant.now(), 1))
        .isInstanceOf(IllegalTransactionStateException.class);
  }

  private static String recipient(MimeMessage m) {
    try {
      return m.getRecipients(Message.RecipientType.TO)[0].toString();
    } catch (jakarta.mail.MessagingException e) {
      throw new IllegalStateException(e);
    }
  }

  private Incident publish(String group, String project, Severity severity) {
    Incident draft = incidents.create(org, group, details("Incydent", project, severity), analyst);
    return incidents.changeStatus(
        IncidentId.parse(draft.getPublicId()), IncidentStatus.PUBLISHED, analyst);
  }

  private List<Notification> inbox(AppUser user) {
    return notifications.inbox(user, Pageable.ofSize(50)).getContent();
  }

  private Subscription follow(
      AppUser user, SubscriptionTarget type, long id, NotificationChannel channel) {
    Subscription s = subscriptions.follow(user, type, id);
    return subscriptions.configure(user, s.getId(), null, channel);
  }

  private long orgId() {
    return organizations.get(org).getId();
  }

  private long groupId(String slug) {
    return organizations.getGroup(org, slug).getId();
  }

  private long projectId() {
    return organizations.getProject(org, "sklep").getId();
  }

  private AppUser verified(AppUser user) {
    user.verifyEmail(Instant.now());
    return users.save(user);
  }

  private static IncidentDetails details(String title, String project, Severity severity) {
    return new IncidentDetails(
        title,
        "Podsumowanie tajne",
        "Opis tajny",
        null,
        null,
        null,
        severity,
        project,
        Instant.now(),
        null,
        Set.of());
  }

  @Test
  void timelineEntryNotifiesOnlyThoseWhoSeeDetails() {
    AppUser member = verified(TestData.user(users, Role.READER));
    memberships.add(org, member.getEmail(), MemberRole.REPORTER);
    follow(reader, SubscriptionTarget.ORGANIZATION, orgId(), NotificationChannel.EMAIL_INSTANT);
    follow(member, SubscriptionTarget.ORGANIZATION, orgId(), NotificationChannel.IN_APP);

    IncidentId draft =
        incidents.create(org, "web", details("Szkic", null, Severity.LOW), analyst).getIncidentId();
    entry(draft);
    assertThat(inbox(member)).isEmpty();

    IncidentId id = publish("web", null, Severity.HIGH).getIncidentId();
    entry(id);
    assertThat(inbox(reader))
        .extracting(Notification::getEventType)
        .contains(NotificationEvent.TIMELINE_ENTRY);
    assertThat(outbox.findByRecipientOrderByIdAsc(reader.getEmail()).getLast())
        .satisfies(mail -> {
          assertThat(mail.getSubject()).contains("nowy wpis osi czasu");
          assertThat(mail.getBody()).doesNotContain("Poufny przebieg");
        });

    incidents.hideDetails(id, true);
    int before = inbox(reader).size();
    entry(id);
    assertThat(inbox(reader)).hasSize(before);
    assertThat(inbox(member))
        .filteredOn(n -> n.getEventType() == NotificationEvent.TIMELINE_ENTRY)
        .hasSize(2);
  }

  private void entry(IncidentId id) {
    diagnosis.addEntry(id, TimelineEntryType.ANALYSIS, Instant.now(), "Poufny przebieg", analyst);
  }
}
