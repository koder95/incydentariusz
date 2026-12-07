package pl.koder95.incydentariusz.organization;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import pl.koder95.incydentariusz.user.AppUser;

/** Slug organizacji, którego może użyć tylko jego właściciel. */
@Entity
@Table(name = "reserved_slug")
public class ReservedSlug {

  @Id
  @Column(length = 16)
  private String slug;

  /** Właściciel; {@code null} oznacza konto właściciela serwisu. */
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "owner_user_id")
  private AppUser owner;

  @Column(length = 300)
  private String reason;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  protected ReservedSlug() {}

  ReservedSlug(String slug, AppUser owner, String reason, Instant createdAt) {
    this.slug = Objects.requireNonNull(slug);
    this.owner = owner;
    this.reason = reason;
    this.createdAt = Objects.requireNonNull(createdAt);
  }

  public String getSlug() {
    return slug;
  }

  public AppUser getOwner() {
    return owner;
  }

  public String getReason() {
    return reason;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
