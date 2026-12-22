package pl.koder95.incydentariusz.project;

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
import java.util.Objects;
import pl.koder95.incydentariusz.organization.Organization;

/** Projekt (produkt, usługa) organizacji, którego może dotyczyć incydent. */
@Entity
@Table(name = "project")
public class Project {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "organization_id", nullable = false, updatable = false)
  private Organization organization;

  @Column(nullable = false, length = 40)
  private String slug;

  @Column(nullable = false, length = 200)
  private String name;

  @Column(name = "repo_url", length = 500)
  private String repoUrl;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  protected Project() {}

  public Project(
      Organization organization, String slug, String name, String repoUrl, Instant createdAt) {
    this.organization = Objects.requireNonNull(organization);
    this.slug = Objects.requireNonNull(slug);
    this.name = Objects.requireNonNull(name);
    this.repoUrl = repoUrl;
    this.createdAt = Objects.requireNonNull(createdAt);
  }

  /** Zmienia nazwę i adres repozytorium; slug pozostaje bez zmian. */
  public void describe(String name, String repoUrl) {
    this.name = Objects.requireNonNull(name);
    this.repoUrl = repoUrl;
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

  public String getName() {
    return name;
  }

  public String getRepoUrl() {
    return repoUrl;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
