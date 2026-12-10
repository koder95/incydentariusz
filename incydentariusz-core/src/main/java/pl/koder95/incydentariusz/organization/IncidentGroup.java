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

/**
 * Grupa incydentów organizacji. Jej slug to część {@code BBB} identyfikatora {@code
 * INC-AAA-BBB-YYYY-NNNN}; każda organizacja ma własne grupy, a numeracja biegnie osobno w każdej
 * grupie i roku. Grupy {@code INF} wymaga rejestracja informatora.
 */
@Entity
@Table(name = "incident_group")
public class IncidentGroup {

  /** Slug grupy, której wymaga rejestracja informatora w centralnym rejestrze. */
  public static final String INFORMANT_GROUP_SLUG = "inf";

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "organization_id", nullable = false, updatable = false)
  private Organization organization;

  @Column(nullable = false, length = 16)
  private String slug;

  @Column(nullable = false, length = 100)
  private String name;

  @Column private String description;

  @Column(nullable = false)
  private boolean archived;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  protected IncidentGroup() {}

  IncidentGroup(
      Organization organization, String slug, String name, String description, Instant createdAt) {
    this.organization = Objects.requireNonNull(organization);
    this.slug = Objects.requireNonNull(slug);
    this.name = Objects.requireNonNull(name);
    this.description = description;
    this.createdAt = Objects.requireNonNull(createdAt);
  }

  void changeSlug(String slug) {
    this.slug = Objects.requireNonNull(slug);
  }

  void archive() {
    this.archived = true;
  }

  public Long getId() {
    return id;
  }

  public Organization getOrganization() {
    return organization;
  }

  public String getSlug() {
    return slug;
  }

  /** Slug w postaci używanej w identyfikatorach incydentów, np. {@code WEB}. */
  public String getCode() {
    return slug.toUpperCase(Locale.ROOT);
  }

  public String getName() {
    return name;
  }

  public String getDescription() {
    return description;
  }

  public boolean isArchived() {
    return archived;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
