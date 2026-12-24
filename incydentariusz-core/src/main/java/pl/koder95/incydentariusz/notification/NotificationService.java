package pl.koder95.incydentariusz.notification;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import pl.koder95.incydentariusz.access.AccessPolicy;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentRepository;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.incident.IncidentStatusChanged;
import pl.koder95.incydentariusz.incident.TimelineEntryAdded;
import pl.koder95.incydentariusz.mail.MailOutbox;
import pl.koder95.incydentariusz.subscription.FollowedTarget;
import pl.koder95.incydentariusz.subscription.NotificationChannel;
import pl.koder95.incydentariusz.subscription.Subscription;
import pl.koder95.incydentariusz.subscription.SubscriptionRepository;
import pl.koder95.incydentariusz.subscription.SubscriptionService;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.vulnerability.RemediationPublished;

/**
 * Powiadomienia: tworzenie po zdarzeniach incydentów, skrzynka konta i dzienne podsumowania e-mail.
 */
@Service
@Transactional
public class NotificationService {

  private final NotificationRepository notifications;
  private final IncidentRepository incidents;
  private final SubscriptionRepository subscriptions;
  private final SubscriptionService subscriptionService;
  private final MailOutbox outbox;
  private final NotificationMessages messages;
  private final AccessPolicy access;
  private final Clock clock;

  NotificationService(
      NotificationRepository notifications,
      IncidentRepository incidents,
      SubscriptionRepository subscriptions,
      SubscriptionService subscriptionService,
      MailOutbox outbox,
      NotificationMessages messages,
      AccessPolicy access,
      Clock clock) {
    this.notifications = notifications;
    this.incidents = incidents;
    this.subscriptions = subscriptions;
    this.subscriptionService = subscriptionService;
    this.outbox = outbox;
    this.messages = messages;
    this.access = access;
    this.clock = clock;
  }

  /**
   * Po zatwierdzonej zmianie statusu tworzy powiadomienia subskrybentów: jedno na konto, nawet gdy
   * pasuje kilka subskrypcji (wtedy liczy się najsilniejszy kanał). Pomija autora zmiany, konta
   * wyłączone i niepotwierdzone, subskrypcje z progiem ważności wyższym niż incydent oraz szkice.
   */
  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void onStatusChanged(IncidentStatusChanged event) {
    Incident incident = incidents.findById(event.incidentId()).orElse(null);
    if (incident == null || !event.current().isPublic()) {
      return;
    }
    fanOut(
        incident,
        event.isPublication() ? NotificationEvent.PUBLISHED : NotificationEvent.STATUS_CHANGED,
        event.current(),
        event.actorId());
  }

  /**
   * Po zatwierdzonej publikacji raportu naprawczego powiadamia subskrybentów incydentu (z tymi
   * samymi regułami co przy zmianie statusu). Przy ukrytych szczegółach raport jest tajemnicą
   * zespołu, więc powiadomienie dostają tylko członkowie organizacji (R-SUB-5).
   */
  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void onRemediationPublished(RemediationPublished event) {
    incidents
        .findById(event.incidentId())
        .filter(i -> i.getStatus().isPublic())
        .ifPresent(i ->
            fanOut(i, NotificationEvent.REMEDIATION_PUBLISHED, i.getStatus(), event.actorId()));
  }

  /**
   * Po zatwierdzonym dodaniu wpisu osi czasu powiadamia subskrybentów; przy ukrytych szczegółach
   * tylko członków organizacji (R-SUB-5). Powiadomienie nie zawiera treści wpisu.
   */
  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void onTimelineEntryAdded(TimelineEntryAdded event) {
    incidents
        .findById(event.incidentId())
        .filter(i -> i.getStatus().isPublic())
        .ifPresent(
            i -> fanOut(i, NotificationEvent.TIMELINE_ENTRY, i.getStatus(), event.actorId()));
  }

  private void fanOut(
      Incident incident, NotificationEvent type, IncidentStatus status, Long actorId) {
    List<Subscription> matching =
        subscriptions.findMatching(
            incident.getOwnerOrganization().getId(),
            incident.getProject() == null ? -1 : incident.getProject().getId(),
            incident.getGroup().getId(),
            incident.getId());
    Map<Long, Subscription> strongest = new LinkedHashMap<>();
    for (Subscription s : matching) {
      AppUser user = s.getUser();
      if (Objects.equals(user.getId(), actorId)
          || !user.isEnabled()
          || !user.isEmailVerified()
          || !access.canView(user, incident)
          || type.concernsDetails() && !access.canSeeDetails(user, incident)
          || !incident.getSeverity().atLeast(s.getMinSeverity())) {
        continue;
      }
      strongest.merge(
          user.getId(), s, (a, b) -> b.getChannel().ordinal() > a.getChannel().ordinal() ? b : a);
    }
    Instant now = clock.instant();
    for (Subscription s : strongest.values()) {
      Notification n =
          notifications.save(
              new Notification(s.getUser(), incident, type, status, s.getChannel(), now));
      if (s.getChannel() == NotificationChannel.EMAIL_INSTANT) {
        FollowedTarget reason = subscriptionService.describe(List.of(s)).getFirst();
        outbox.enqueue(
            s.getUser().getEmail(),
            messages.subject(n),
            messages.instantBody(n, reason),
            messages.unsubscribeUrl(reason));
      }
    }
  }

  /** Powiadomienia konta od najnowszych. */
  @Transactional(readOnly = true)
  public Page<Notification> inbox(AppUser user, Pageable pageable) {
    return notifications.findByUserIdOrderByCreatedAtDescIdDesc(user.getId(), pageable);
  }

  /** Liczba nieprzeczytanych powiadomień konta. */
  @Transactional(readOnly = true)
  public long unreadCount(AppUser user) {
    return user == null ? 0 : notifications.countByUserIdAndReadAtIsNull(user.getId());
  }

  /**
   * Oznacza powiadomienie jako przeczytane.
   *
   * @return identyfikator publiczny incydentu, którego dotyczy
   * @throws ResourceNotFoundException gdy powiadomienie nie należy do konta
   */
  public String open(AppUser user, long notificationId) {
    Notification n =
        notifications
            .findByIdAndUserId(notificationId, user.getId())
            .orElseThrow(() -> new ResourceNotFoundException("Nie ma takiego powiadomienia."));
    n.markRead(clock.instant());
    return n.getIncident().getPublicId();
  }

  /** Oznacza wszystkie powiadomienia konta jako przeczytane. */
  public void markAllRead(AppUser user) {
    notifications.markAllRead(user.getId(), clock.instant());
  }

  /**
   * Dla każdego konta z zaległymi powiadomieniami kanału dziennego kolejkuje jedno podsumowanie i
   * oznacza powiadomienia jako ujęte w nim. Uruchamiane codziennie (domyślnie o 7:00) przez proxy
   * komponentu, czyli w transakcji.
   *
   * @return liczba zakolejkowanych podsumowań
   */
  @Scheduled(
      cron = "${incydentariusz.mail.digest-cron:0 0 7 * * *}",
      zone = "${incydentariusz.time-zone:Europe/Warsaw}")
  public int sendDigests() {
    Instant now = clock.instant();
    int sent = 0;
    for (Long userId : notifications.findUsersAwaitingDigest(NotificationChannel.EMAIL_DIGEST)) {
      List<Notification> pending =
          notifications.findByUserIdAndChannelAndDigestedAtIsNullOrderByCreatedAtAsc(
              userId, NotificationChannel.EMAIL_DIGEST);
      if (pending.isEmpty()) {
        continue;
      }
      AppUser user = pending.getFirst().getUser();
      pending.forEach(n -> n.markDigested(now));
      if (!user.isEnabled()) {
        continue;
      }
      List<FollowedTarget> digestSubscriptions =
          subscriptionService.list(user).stream()
              .filter(t -> t.subscription().getChannel() == NotificationChannel.EMAIL_DIGEST)
              .toList();
      outbox.enqueue(
          user.getEmail(),
          messages.digestSubject(pending),
          messages.digestBody(pending, digestSubscriptions),
          null);
      sent++;
    }
    return sent;
  }
}
