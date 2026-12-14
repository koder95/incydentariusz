package pl.koder95.incydentariusz.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;

/** Jednorazowy link potwierdzający adres e-mail; w bazie tylko skrót tokenu. */
@Entity
@Table(name = "email_verification")
class EmailVerification {

  @Id
  @Column(name = "token_hash", length = 64)
  private String tokenHash;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "user_id", nullable = false, updatable = false)
  private AppUser user;

  @Column(name = "expires_at", nullable = false)
  private Instant expiresAt;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  protected EmailVerification() {}

  EmailVerification(String tokenHash, AppUser user, Instant createdAt, Instant expiresAt) {
    this.tokenHash = Objects.requireNonNull(tokenHash);
    this.user = Objects.requireNonNull(user);
    this.createdAt = Objects.requireNonNull(createdAt);
    this.expiresAt = Objects.requireNonNull(expiresAt);
  }

  AppUser getUser() {
    return user;
  }

  Instant getExpiresAt() {
    return expiresAt;
  }

  Instant getCreatedAt() {
    return createdAt;
  }
}
