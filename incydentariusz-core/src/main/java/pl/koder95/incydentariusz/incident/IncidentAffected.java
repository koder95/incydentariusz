package pl.koder95.incydentariusz.incident;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.project.Project;

/** Dodatkowy podmiot dotknięty incydentem: projekt albo cała organizacja (R-INC-10). */
@Entity
@Table(name = "incident_affected")
public class IncidentAffected {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "incident_id", nullable = false, updatable = false)
  private Incident incident;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "organization_id", nullable = false, updatable = false)
  private Organization organization;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "project_id", updatable = false)
  private Project project;

  protected IncidentAffected() {}

  IncidentAffected(Incident incident, Party party) {
    this.incident = incident;
    this.organization = party.organization();
    this.project = party.project();
  }

  /**
   * Podmiot wskazany w treści incydentu.
   *
   * @param organization organizacja
   * @param project jej projekt albo {@code null}, gdy chodzi o całą organizację
   */
  record Party(Organization organization, Project project) {

    /** Klucz podmiotu, niezależny od zmian nazw. */
    String key() {
      return project == null ? "o" + organization.getId() : "p" + project.getId();
    }
  }

  Party party() {
    return new Party(organization, project);
  }

  public Organization getOrganization() {
    return organization;
  }

  /** Projekt albo {@code null}, gdy dotknięta jest cała organizacja. */
  public Project getProject() {
    return project;
  }

  /** Nazwa do wyświetlenia: „Organizacja” albo „Organizacja / Projekt”. */
  public String getName() {
    return project == null
        ? organization.getName()
        : organization.getName() + " / " + project.getName();
  }

  /** Wartość w formularzu: {@code organizacja} albo {@code organizacja/projekt} (slugi). */
  public String getReference() {
    return project == null
        ? organization.getSlug()
        : organization.getSlug() + "/" + project.getSlug();
  }
}
