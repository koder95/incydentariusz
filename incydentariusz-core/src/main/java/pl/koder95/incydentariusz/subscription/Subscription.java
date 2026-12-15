package pl.koder95.incydentariusz.subscription;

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
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.user.AppUser;

/**
 * Subskrypcja konta: cel (organizacja, projekt, grupa albo incydent), próg ważności i kanał
 * powiadomień. Cel jest wskazany typem i identyfikatorem wewnętrznym, bez klucza obcego, bo typy
 * celów mają różne tabele.
 */
@Entity
@Table(name = "subscription")
public class Subscription {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "user_id", nullable = false, updatable = false)
  private AppUser user;

  @Enumerated(EnumType.STRING)
  @Column(name = "target_type", nullable = false, updatable = false, length = 16)
  private SubscriptionTarget targetType;

  @Column(name = "target_id", nullable = false, updatable = false)
  private long targetId;

  @Enumerated(EnumType.STRING)
  @Column(name = "min_severity", length = 16)
  private Severity minSeverity;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private NotificationChannel channel;

  @Column(name = "unsubscribe_token", nullable = false, updatable = false, length = 64)
  private String unsubscribeToken;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  protected Subscription() {}

  Subscription(
      AppUser user,
      SubscriptionTarget targetType,
      long targetId,
      NotificationChannel channel,
      String unsubscribeToken,
      Instant createdAt) {
    this.user = Objects.requireNonNull(user);
    this.targetType = Objects.requireNonNull(targetType);
    this.targetId = targetId;
    this.channel = Objects.requireNonNull(channel);
    this.unsubscribeToken = Objects.requireNonNull(unsubscribeToken);
    this.createdAt = createdAt;
  }

  void configure(Severity minSeverity, NotificationChannel channel) {
    this.minSeverity = minSeverity;
    this.channel = Objects.requireNonNull(channel);
  }

  public Long getId() {
    return id;
  }

  public AppUser getUser() {
    return user;
  }

  public SubscriptionTarget getTargetType() {
    return targetType;
  }

  public long getTargetId() {
    return targetId;
  }

  /** Najniższa ważność, o której powiadamiać; {@code null} oznacza wszystkie. */
  public Severity getMinSeverity() {
    return minSeverity;
  }

  public NotificationChannel getChannel() {
    return channel;
  }

  public String getUnsubscribeToken() {
    return unsubscribeToken;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
