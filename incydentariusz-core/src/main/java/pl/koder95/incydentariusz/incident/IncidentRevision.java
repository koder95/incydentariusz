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
import pl.koder95.incydentariusz.user.AppUser;

/**
 * Rewizja incydentu: kto, kiedy i co zmienił, z pełną treścią po zmianie. Niezmienna, poza treścią
 * usuniętą przez administrację (R-LAW-7).
 */
@Entity
@Table(name = "incident_revision")
class IncidentRevision {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "incident_id", nullable = false, updatable = false)
  private Incident incident;

  @Column(nullable = false, updatable = false)
  private int number;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, updatable = false, length = 16)
  private RevisionKind kind;

  /** Nazwy {@link RevisionField} rozdzielone przecinkami. */
  @Column(name = "changed_fields", nullable = false, updatable = false)
  private String changedFields;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, updatable = false, length = 16)
  private IncidentStatus status;

  @Column(name = "details_hidden", nullable = false, updatable = false)
  private boolean detailsHidden;

  /** Zmienia się tylko przy usuwaniu treści przez administrację. */
  @Column(nullable = false)
  private String snapshot;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "author_id", updatable = false)
  private AppUser author;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  protected IncidentRevision() {}

  IncidentRevision(
      Incident incident,
      int number,
      RevisionKind kind,
      String changedFields,
      String snapshot,
      AppUser author,
      Instant now) {
    this.incident = incident;
    this.number = number;
    this.kind = kind;
    this.changedFields = changedFields;
    this.status = incident.getStatus();
    this.detailsHidden = incident.isDetailsHidden();
    this.snapshot = snapshot;
    this.author = author;
    this.createdAt = now;
  }

  int getNumber() {
    return number;
  }

  void replaceSnapshot(String snapshot) {
    this.snapshot = snapshot;
  }

  String getSnapshot() {
    return snapshot;
  }
}
