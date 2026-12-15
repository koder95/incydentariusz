package pl.koder95.incydentariusz.notification;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.subscription.NotificationChannel;
import pl.koder95.incydentariusz.user.AppUser;

/** Powiadomienie w skrzynce konta o zdarzeniu incydentu. */
@Entity
@Table(name = "notification")
public class Notification {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "user_id", nullable = false, updatable = false)
  private AppUser user;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "incident_id", nullable = false, updatable = false)
  private Incident incident;

  @Enumerated(EnumType.STRING)
  @Column(name = "event_type", nullable = false, updatable = false, length = 24)
  private NotificationEvent eventType;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, updatable = false, length = 16)
  private IncidentStatus status;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, updatable = false, length = 16)
  private NotificationChannel channel;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "read_at")
  private Instant readAt;

  @Column(name = "digested_at")
  private Instant digestedAt;

  protected Notification() {}

  Notification(
      AppUser user,
      Incident incident,
      NotificationEvent eventType,
      IncidentStatus status,
      NotificationChannel channel,
      Instant createdAt) {
    this.user = Objects.requireNonNull(user);
    this.incident = Objects.requireNonNull(incident);
    this.eventType = Objects.requireNonNull(eventType);
    this.status = Objects.requireNonNull(status);
    this.channel = Objects.requireNonNull(channel);
    this.createdAt = createdAt;
  }

  void markRead(Instant now) {
    if (readAt == null) {
      readAt = now;
    }
  }

  void markDigested(Instant now) {
    digestedAt = now;
  }

  public Long getId() {
    return id;
  }

  public AppUser getUser() {
    return user;
  }

  public Incident getIncident() {
    return incident;
  }

  public NotificationEvent getEventType() {
    return eventType;
  }

  /** Status incydentu po zdarzeniu. */
  public IncidentStatus getStatus() {
    return status;
  }

  public NotificationChannel getChannel() {
    return channel;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public boolean isUnread() {
    return readAt == null;
  }
}
