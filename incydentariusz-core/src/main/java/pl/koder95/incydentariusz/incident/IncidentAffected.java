package pl.koder95.incydentariusz.incident;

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
import java.time.temporal.ChronoUnit;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.project.Project;
import pl.koder95.incydentariusz.user.AppUser;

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

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private AffectedStatus status;

  @Column(name = "decided_at")
  private Instant decidedAt;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "decided_by_id")
  private AppUser decidedBy;

  @Column(nullable = false)
  private boolean hidden;

  @Enumerated(EnumType.STRING)
  @Column(name = "hide_request", nullable = false, length = 16)
  private HideRequest hideRequest = HideRequest.NONE;

  @Column(name = "hide_reason", length = 500)
  private String hideReason;

  @Column(name = "hide_requested_at")
  private Instant hideRequestedAt;

  @Column(name = "in_central", nullable = false)
  private boolean inCentral;

  @Column(name = "central_confirmed", nullable = false)
  private boolean centralConfirmed;

  protected IncidentAffected() {}

  IncidentAffected(Incident incident, Party party) {
    this.incident = incident;
    this.organization = party.organization();
    this.project = party.project();
    // Własnych projektów nie trzeba potwierdzać: wskazuje je zespół tej samej organizacji.
    boolean own = organization.getId().equals(incident.getOwnerOrganization().getId());
    this.status = own ? AffectedStatus.CONFIRMED : AffectedStatus.PENDING;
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

  void decide(boolean confirmed, AppUser actor, Instant now) {
    this.status = confirmed ? AffectedStatus.CONFIRMED : AffectedStatus.REJECTED;
    this.decidedBy = actor;
    this.decidedAt = now;
  }

  void requestHide(String reason, Instant now) {
    // Milisekundy, bo ta wartość wraca z centrali i jest porównywana.
    this.hideRequestedAt = now.truncatedTo(ChronoUnit.MILLIS);
    this.hideRequest = HideRequest.PENDING;
    this.hideReason = reason;
  }

  /** Wniosek przysłany przez informatora; rozpatrzony wcześniej nie wraca. */
  void receiveHideRequest(Instant at, String reason) {
    if (hideRequestedAt != null && !at.isAfter(hideRequestedAt)) {
      return;
    }
    this.hideRequestedAt = at;
    if (!hidden) {
      this.hideRequest = HideRequest.PENDING;
      this.hideReason = reason == null ? null : reason.substring(0, Math.min(reason.length(), 500));
    }
  }

  /** Zapisuje u informatora stan powiązania w centrali. */
  void follow(AffectedRuling ruling, Instant now) {
    this.inCentral = true;
    this.centralConfirmed = ruling.state() == AffectedRuling.State.CONFIRMED;
    if (centralConfirmed && !isConfirmed()) {
      decide(true, null, now);
    } else if (ruling.state() == AffectedRuling.State.REJECTED && isConfirmed()) {
      decide(false, null, now);
    }
    boolean answered =
        hideRequest == HideRequest.PENDING
            && ruling.hideRequestedAt() != null
            && !hideRequestedAt.isAfter(ruling.hideRequestedAt())
            && ruling.hideRequest() != HideRequest.PENDING;
    if (hidden != ruling.hidden()) {
      hide(ruling.hidden());
    } else if (answered) {
      if (ruling.hideRequest() == HideRequest.DECLINED) {
        declineHide();
      } else {
        hide(hidden);
      }
    }
  }

  void declineHide() {
    this.hideRequest = HideRequest.DECLINED;
  }

  void hide(boolean hidden) {
    this.hidden = hidden;
    this.hideRequest = HideRequest.NONE;
    this.hideReason = null;
  }

  public Long getId() {
    return id;
  }

  public Incident getIncident() {
    return incident;
  }

  public AffectedStatus getStatus() {
    return status;
  }

  /** Czy wskazanie wolno pokazać osobom spoza zespołu incydentu. */
  public boolean isPublic() {
    return isConfirmed() && !hidden;
  }

  /** Czy powiązanie ukryła centrala. */
  public boolean isHidden() {
    return hidden;
  }

  public HideRequest getHideRequest() {
    return hideRequest;
  }

  /** Chwila najnowszego wniosku o ukrycie albo {@code null}. */
  public Instant getHideRequestedAt() {
    return hideRequestedAt;
  }

  /** Czy u informatora: centrala zna to powiązanie, więc można wnioskować o jego ukrycie. */
  public boolean isInCentral() {
    return inCentral;
  }

  /** Czy u informatora: powiązanie potwierdziła centrala, więc nie można go wycofać. */
  public boolean isCentralConfirmed() {
    return centralConfirmed;
  }

  /** Uzasadnienie wniosku o ukrycie albo {@code null}. */
  public String getHideReason() {
    return hideReason;
  }

  public boolean isConfirmed() {
    return status == AffectedStatus.CONFIRMED;
  }

  /** Chwila decyzji wskazanej organizacji albo {@code null}. */
  public Instant getDecidedAt() {
    return decidedAt;
  }

  /** Osoba, która podjęła decyzję, albo {@code null}. */
  public AppUser getDecidedBy() {
    return decidedBy;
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
