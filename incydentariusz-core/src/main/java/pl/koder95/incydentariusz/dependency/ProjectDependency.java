package pl.koder95.incydentariusz.dependency;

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
import pl.koder95.incydentariusz.project.Project;

/** Zależność projektu (biblioteka, obraz, pakiet). Dane zastrzeżone (R-DEP-3). */
@Entity
@Table(name = "project_dependency")
public class ProjectDependency {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "project_id", nullable = false, updatable = false)
  private Project project;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private DependencyEcosystem ecosystem;

  @Column(nullable = false, length = 300)
  private String name;

  @Column(nullable = false, length = 100)
  private String version;

  @Column(length = 500)
  private String purl;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  protected ProjectDependency() {}

  ProjectDependency(Project project, DependencyDetails details, Instant now) {
    this.project = Objects.requireNonNull(project);
    this.createdAt = now;
    describe(details, now);
  }

  void describe(DependencyDetails details, Instant now) {
    this.ecosystem = details.ecosystem();
    this.name = details.name();
    this.version = details.version();
    this.purl = details.purl();
    this.updatedAt = now;
  }

  public Long getId() {
    return id;
  }

  public Project getProject() {
    return project;
  }

  public DependencyEcosystem getEcosystem() {
    return ecosystem;
  }

  public String getName() {
    return name;
  }

  /** Wersja albo zakres wersji. */
  public String getVersion() {
    return version;
  }

  /** Identyfikator purl albo {@code null}. */
  public String getPurl() {
    return purl;
  }

  public Instant getUpdatedAt() {
    return updatedAt;
  }
}
