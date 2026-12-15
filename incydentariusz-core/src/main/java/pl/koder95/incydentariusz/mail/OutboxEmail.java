package pl.koder95.incydentariusz.mail;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/** Wiadomość e-mail w kolejce do wysłania. */
@Entity
@Table(name = "outbox_email")
public class OutboxEmail {

  /** Najwięcej prób; po ostatniej nieudanej wiadomość dostaje status {@link Status#FAILED}. */
  static final int MAX_ATTEMPTS = 5;

  /** Przerwy przed kolejnymi próbami (po 1., 2., 3. i 4. nieudanej). */
  private static final List<Duration> BACKOFF =
      List.of(
          Duration.ofMinutes(1),
          Duration.ofMinutes(5),
          Duration.ofMinutes(30),
          Duration.ofHours(2));

  /** Stan wiadomości. */
  public enum Status {
    PENDING,
    SENT,
    FAILED
  }

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, updatable = false, length = 254)
  private String recipient;

  @Column(nullable = false, updatable = false, length = 300)
  private String subject;

  @Column(nullable = false, updatable = false)
  private String body;

  @Column(name = "unsubscribe_url", updatable = false, length = 500)
  private String unsubscribeUrl;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private Status status;

  @Column(nullable = false)
  private int attempts;

  @Column(name = "next_attempt_at", nullable = false)
  private Instant nextAttemptAt;

  @Column(name = "last_error", length = 1000)
  private String lastError;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "sent_at")
  private Instant sentAt;

  protected OutboxEmail() {}

  OutboxEmail(String recipient, String subject, String body, String unsubscribeUrl, Instant now) {
    this.recipient = Objects.requireNonNull(recipient);
    this.subject = subject.length() > 300 ? subject.substring(0, 299) + "…" : subject;
    this.body = Objects.requireNonNull(body);
    this.unsubscribeUrl = unsubscribeUrl;
    this.status = Status.PENDING;
    this.nextAttemptAt = now;
    this.createdAt = now;
  }

  void sent(Instant now) {
    attempts++;
    status = Status.SENT;
    sentAt = now;
    lastError = null;
  }

  void failed(String error, Instant now) {
    attempts++;
    lastError = error == null ? null : error.substring(0, Math.min(error.length(), 1000));
    if (attempts >= MAX_ATTEMPTS) {
      status = Status.FAILED;
    } else {
      nextAttemptAt = now.plus(BACKOFF.get(attempts - 1));
    }
  }

  public Long getId() {
    return id;
  }

  public String getRecipient() {
    return recipient;
  }

  public String getSubject() {
    return subject;
  }

  public String getBody() {
    return body;
  }

  public String getUnsubscribeUrl() {
    return unsubscribeUrl;
  }

  public Status getStatus() {
    return status;
  }

  public int getAttempts() {
    return attempts;
  }

  public Instant getNextAttemptAt() {
    return nextAttemptAt;
  }

  public String getLastError() {
    return lastError;
  }
}
