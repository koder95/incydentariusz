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

/** Wpis osi czasu incydentu. */
@Entity
@Table(name = "timeline_entry")
public class TimelineEntry {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "incident_id", nullable = false, updatable = false)
  private Incident incident;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private TimelineEntryType type;

  @Column(name = "occurred_at", nullable = false)
  private Instant occurredAt;

  @Column(name = "date_only", nullable = false)
  private boolean dateOnly;

  @Column(name = "text_md", nullable = false)
  private String textMd;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "author_id", updatable = false)
  private AppUser author;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  protected TimelineEntry() {}

  TimelineEntry(Incident incident, AppUser author, Instant now) {
    this.incident = incident;
    this.author = author;
    this.createdAt = now;
  }

  void describe(
      TimelineEntryType type, Instant occurredAt, boolean dateOnly, String textMd, Instant now) {
    this.dateOnly = dateOnly;
    this.type = type;
    this.occurredAt = occurredAt;
    this.textMd = textMd;
    this.updatedAt = now;
  }

  public Long getId() {
    return id;
  }

  public TimelineEntryType getType() {
    return type;
  }

  public Instant getOccurredAt() {
    return occurredAt;
  }

  /** Czy znany jest tylko dzień; {@link #getOccurredAt()} wskazuje wtedy jego południe. */
  public boolean isDateOnly() {
    return dateOnly;
  }

  /** Treść w Markdownie. */
  public String getTextMd() {
    return textMd;
  }

  /** Osoba, która dodała wpis; {@code null}, gdy jej konto usunięto. */
  public AppUser getAuthor() {
    return author;
  }
}
