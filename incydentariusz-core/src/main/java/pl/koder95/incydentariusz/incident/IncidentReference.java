package pl.koder95.incydentariusz.incident;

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

/** Źródło dotyczące incydentu, np. komunikat producenta albo raport CERT. */
@Entity
@Table(name = "incident_reference")
public class IncidentReference {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "incident_id", nullable = false, updatable = false)
  private Incident incident;

  @Column(nullable = false, length = 200)
  private String label;

  @Column(nullable = false, length = 500)
  private String url;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  protected IncidentReference() {}

  IncidentReference(Incident incident, Instant now) {
    this.incident = incident;
    this.createdAt = now;
  }

  void describe(String label, String url) {
    this.label = label;
    this.url = url;
  }

  public Long getId() {
    return id;
  }

  public String getLabel() {
    return label;
  }

  /** Pełny adres HTTPS. */
  public String getUrl() {
    return url;
  }
}
