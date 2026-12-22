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

/** Wskaźnik kompromitacji (IoC) incydentu. */
@Entity
@Table(name = "incident_ioc")
public class IncidentIoc {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "incident_id", nullable = false, updatable = false)
  private Incident incident;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private IocType type;

  @Column(name = "value", nullable = false, length = IocValues.MAX_LENGTH)
  private String value;

  @Column(length = 500)
  private String note;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  protected IncidentIoc() {}

  IncidentIoc(Incident incident, Instant now) {
    this.incident = incident;
    this.createdAt = now;
  }

  void describe(IocType type, String value, String note) {
    this.type = type;
    this.value = value;
    this.note = note;
  }

  public Long getId() {
    return id;
  }

  public IocType getType() {
    return type;
  }

  /** Wartość znormalizowana przez {@link IocValues}. */
  public String getValue() {
    return value;
  }

  public String getNote() {
    return note;
  }
}
