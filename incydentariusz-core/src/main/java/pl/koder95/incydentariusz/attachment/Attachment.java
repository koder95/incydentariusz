package pl.koder95.incydentariusz.attachment;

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
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.user.AppUser;

/** Dane załącznika incydentu; plik leży na wolumenie ({@link AttachmentStorage}). */
@Entity
@Table(name = "attachment")
public class Attachment {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "incident_id", nullable = false, updatable = false)
  private Incident incident;

  @Column(name = "storage_name", nullable = false, updatable = false, length = 36)
  private String storageName;

  @Column(name = "file_name", nullable = false, updatable = false, length = 200)
  private String fileName;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, updatable = false, length = 8)
  private AttachmentFormat format;

  @Column(name = "size_bytes", nullable = false, updatable = false)
  private long size;

  @Column(nullable = false, updatable = false, length = 64)
  private String sha256;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "author_id", updatable = false)
  private AppUser author;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  protected Attachment() {}

  Attachment(
      Incident incident,
      AttachmentStorage.Stored stored,
      String fileName,
      AttachmentFormat format,
      AppUser author,
      Instant now) {
    this.incident = Objects.requireNonNull(incident);
    this.storageName = stored.name();
    this.size = stored.size();
    this.sha256 = stored.sha256();
    this.fileName = fileName;
    this.format = format;
    this.author = author;
    this.createdAt = now;
  }

  public Long getId() {
    return id;
  }

  public Incident getIncident() {
    return incident;
  }

  String getStorageName() {
    return storageName;
  }

  /** Nazwa podana przez użytkownika, bez ścieżki i znaków sterujących. */
  public String getFileName() {
    return fileName;
  }

  public AttachmentFormat getFormat() {
    return format;
  }

  /** Rozmiar w bajtach. */
  public long getSize() {
    return size;
  }

  public String getSha256() {
    return sha256;
  }

  /** Kto dodał plik; {@code null}, gdy konto usunięto. */
  public AppUser getAuthor() {
    return author;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
