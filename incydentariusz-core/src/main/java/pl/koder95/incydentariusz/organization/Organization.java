package pl.koder95.incydentariusz.organization;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import pl.koder95.incydentariusz.user.AppUser;

/**
 * Organizacja (podmiot), której dotyczą incydenty. Jej slug to część {@code AAA} identyfikatora
 * {@code INC-AAA-BBB-YYYY-NNNN}.
 */
@Entity
@Table(name = "organization")
public class Organization {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, length = 16)
  private String slug;

  @Column(nullable = false, length = 200)
  private String name;

  @Column(length = 500)
  private String website;

  @Column private String description;

  @Column(nullable = false)
  private boolean verified;

  /** Właściciel; {@code null} oznacza konto właściciela serwisu (ACME, KDR). */
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "owner_user_id")
  private AppUser owner;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  protected Organization() {}

  Organization(String slug, String name, AppUser owner, Instant createdAt) {
    this.slug = Objects.requireNonNull(slug);
    this.name = Objects.requireNonNull(name);
    this.owner = owner;
    this.createdAt = Objects.requireNonNull(createdAt);
  }

  void changeSlug(String slug) {
    this.slug = Objects.requireNonNull(slug);
  }

  void markVerified(boolean verified) {
    this.verified = verified;
  }

  void describe(String name, String website, String description) {
    this.name = Objects.requireNonNull(name);
    this.website = website;
    this.description = description;
  }

  public Long getId() {
    return id;
  }

  public String getSlug() {
    return slug;
  }

  /** Slug w postaci używanej w identyfikatorach incydentów, np. {@code ACME}. */
  public String getCode() {
    return slug.toUpperCase(Locale.ROOT);
  }

  public String getName() {
    return name;
  }

  public String getWebsite() {
    return website;
  }

  public String getDescription() {
    return description;
  }

  public boolean isVerified() {
    return verified;
  }

  public AppUser getOwner() {
    return owner;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
