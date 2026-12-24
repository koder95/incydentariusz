package pl.koder95.incydentariusz.incident;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.organization.IncidentGroup;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.project.Project;
import pl.koder95.incydentariusz.taxonomy.Category;
import pl.koder95.incydentariusz.user.AppUser;

/**
 * Incydent bezpieczeństwa. Identyfikator publiczny, organizacja i grupa są niezmienne od
 * utworzenia; incydentu nie przenosi się między grupami.
 */
@Entity
@Table(name = "incident")
public class Incident {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "public_id", nullable = false, length = 64, updatable = false)
  private String publicId;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "owner_organization_id", nullable = false, updatable = false)
  private Organization ownerOrganization;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "group_id", nullable = false, updatable = false)
  private IncidentGroup group;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "project_id")
  private Project project;

  @Column(nullable = false, length = 300)
  private String title;

  @Column(length = 1000)
  private String summary;

  @Column(name = "description_md")
  private String descriptionMd;

  @Column private String impact;

  @Column(name = "root_cause")
  private String rootCause;

  @Column private String recommendations;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private Severity severity;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private IncidentStatus status;

  @Column(name = "detected_at", nullable = false)
  private Instant detectedAt;

  @Column(name = "occurred_at")
  private Instant occurredAt;

  @Column(name = "detected_date_only", nullable = false)
  private boolean detectedDateOnly;

  @Column(name = "occurred_date_only", nullable = false)
  private boolean occurredDateOnly;

  @Column(name = "resolved_at")
  private Instant resolvedAt;

  @Column(name = "published_at")
  private Instant publishedAt;

  @Convert(converter = LeakedDataConverter.class)
  @Column(name = "leaked_data", nullable = false, length = 500)
  private Set<LeakedData> leakedData = Set.of();

  @Column(name = "leaked_data_note", length = 300)
  private String leakedDataNote;

  @Column(name = "details_hidden", nullable = false)
  private boolean detailsHidden;

  @Column(nullable = false)
  private boolean received;

  @Column(name = "blocked_at")
  private Instant blockedAt;

  @Column(name = "block_reason", length = 2000)
  private String blockReason;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "author_id", updatable = false)
  private AppUser author;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  @Version
  @Column(nullable = false)
  private long version;

  @ManyToMany
  @JoinTable(
      name = "incident_category",
      joinColumns = @JoinColumn(name = "incident_id"),
      inverseJoinColumns = @JoinColumn(name = "category_id"))
  private Set<Category> categories = new LinkedHashSet<>();

  // Bez kaskady REFRESH: odświeżenie z blokadą i tak wczytuje kolekcję od nowa, a kaskada zawodzi.
  @OneToMany(
      mappedBy = "incident",
      cascade = {CascadeType.PERSIST, CascadeType.REMOVE},
      orphanRemoval = true)
  private Set<IncidentAffected> affected = new LinkedHashSet<>();

  protected Incident() {}

  Incident(IncidentId incidentId, IncidentGroup group, AppUser author, Instant now) {
    this.publicId = incidentId.format();
    this.group = Objects.requireNonNull(group);
    this.ownerOrganization = group.getOrganization();
    this.author = author;
    this.status = IncidentStatus.DRAFT;
    this.createdAt = now;
    this.updatedAt = now;
  }

  /**
   * Gdy brakuje którejś godziny, porównywane są same dni. Incydentów od informatora to nie dotyczy:
   * sprawdził je w swojej strefie czasowej.
   */
  static void checkDates(IncidentDetails details, ZoneId zone) {
    if (details.occurredAt() == null) {
      return;
    }
    boolean late =
        details.detectedDateOnly() || details.occurredDateOnly()
            ? LocalDate.ofInstant(details.occurredAt(), zone)
                .isAfter(LocalDate.ofInstant(details.detectedAt(), zone))
            : details.occurredAt().isAfter(details.detectedAt());
    if (late) {
      throw new RuleViolationException("Incydent nie mógł wystąpić później, niż go wykryto.");
    }
  }

  void applyDetails(IncidentDetails details, Project project, Collection<Category> categories) {
    if (!details.detectedDateOnly() && !details.occurredDateOnly()) {
      checkDates(details, ZoneOffset.UTC);
    }
    this.title = details.title().strip();
    this.summary = details.summary();
    this.descriptionMd = details.descriptionMd();
    this.impact = details.impact();
    this.rootCause = details.rootCause();
    this.recommendations = details.recommendations();
    this.severity = details.severity();
    this.detectedAt = details.detectedAt();
    this.occurredAt = details.occurredAt();
    this.detectedDateOnly = details.detectedDateOnly();
    this.occurredDateOnly = details.occurredDateOnly();
    this.leakedData = details.leakedData();
    this.leakedDataNote = details.leakedDataNote();
    this.project = project;
    this.categories.clear();
    this.categories.addAll(categories);
  }

  /** Ustawia dodatkowe podmioty; niezmienione wiersze zostają w bazie. */
  void applyAffected(Collection<IncidentAffected.Party> parties) {
    Set<String> wanted =
        parties.stream().map(IncidentAffected.Party::key).collect(Collectors.toSet());
    affected.removeIf(a -> !wanted.contains(a.party().key()));
    affected.forEach(a -> wanted.remove(a.party().key()));
    parties.stream()
        .filter(p -> wanted.remove(p.key()))
        .forEach(p -> affected.add(new IncidentAffected(this, p)));
  }

  void removeAffected(IncidentAffected item) {
    affected.remove(item);
  }

  void changeStatus(IncidentStatus target, Instant now) {
    if (!status.canTransitionTo(target)) {
      throw new RuleViolationException(
          "Nie można zmienić statusu z %s na %s.".formatted(status, target));
    }
    if (status == IncidentStatus.DRAFT && target == IncidentStatus.PUBLISHED) {
      publishedAt = now;
    }
    if (target == IncidentStatus.RESOLVED) {
      resolvedAt = now;
    } else if (status == IncidentStatus.RESOLVED) {
      resolvedAt = null;
    }
    status = target;
  }

  void hideDetails(boolean hidden) {
    this.detailsHidden = hidden;
  }

  /** Ustawia stan przysłany przez informatora. */
  void receive(
      IncidentStatus status, Instant publishedAt, Instant resolvedAt, boolean detailsHidden) {
    this.received = true;
    this.status = status;
    this.publishedAt = publishedAt;
    this.resolvedAt = resolvedAt;
    this.detailsHidden = detailsHidden;
  }

  void block(String reason, Instant now) {
    this.blockedAt = now;
    this.blockReason = reason;
  }

  void unblock() {
    this.blockedAt = null;
    this.blockReason = null;
  }

  /** Usuwa treść wskazanych pól. */
  void erase(Set<ErasableField> fields) {
    for (ErasableField field : fields) {
      switch (field) {
        case TITLE -> title = ErasableField.ERASED_TITLE;
        case SUMMARY -> summary = null;
        case DESCRIPTION -> descriptionMd = null;
        case IMPACT -> impact = null;
        case ROOT_CAUSE -> rootCause = null;
        case RECOMMENDATIONS -> recommendations = null;
        case LEAKED_DATA_NOTE -> leakedDataNote = null;
      }
    }
  }

  void touch(Instant now) {
    this.updatedAt = now;
  }

  public Long getId() {
    return id;
  }

  public String getPublicId() {
    return publicId;
  }

  public IncidentId getIncidentId() {
    return IncidentId.parse(publicId);
  }

  public Organization getOwnerOrganization() {
    return ownerOrganization;
  }

  public IncidentGroup getGroup() {
    return group;
  }

  public Project getProject() {
    return project;
  }

  public String getTitle() {
    return title;
  }

  public String getSummary() {
    return summary;
  }

  public String getDescriptionMd() {
    return descriptionMd;
  }

  public String getImpact() {
    return impact;
  }

  public String getRootCause() {
    return rootCause;
  }

  public String getRecommendations() {
    return recommendations;
  }

  public Severity getSeverity() {
    return severity;
  }

  public IncidentStatus getStatus() {
    return status;
  }

  public Instant getDetectedAt() {
    return detectedAt;
  }

  public Instant getOccurredAt() {
    return occurredAt;
  }

  /** Czy znany jest tylko dzień wykrycia. */
  public boolean isDetectedDateOnly() {
    return detectedDateOnly;
  }

  /** Czy znany jest tylko dzień wystąpienia. */
  public boolean isOccurredDateOnly() {
    return occurredDateOnly;
  }

  public Instant getResolvedAt() {
    return resolvedAt;
  }

  public Instant getPublishedAt() {
    return publishedAt;
  }

  /**
   * Czy szczegóły (opis, diagnoza, oś czasu, IoC, CVE/CWE, raport naprawczy) są ukryte przed
   * osobami spoza organizacji. Tytuł, ważność, status, kategorie i podsumowanie pozostają
   * publiczne.
   */
  public boolean isDetailsHidden() {
    return detailsHidden;
  }

  /** Czy incydent prowadzi informator. W centrali jest wtedy tylko do odczytu. */
  public boolean isReceived() {
    return received;
  }

  /**
   * Czy administracja zablokowała incydent. Widzi go wtedy tylko zespół organizacji, a blokada w
   * centrali trwa mimo kolejnych rewizji od informatora (R-LAW-7).
   */
  public boolean isBlocked() {
    return blockedAt != null;
  }

  public Instant getBlockedAt() {
    return blockedAt;
  }

  /** Uzasadnienie blokady dla zespołu. */
  public String getBlockReason() {
    return blockReason;
  }

  public AppUser getAuthor() {
    return author;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getUpdatedAt() {
    return updatedAt;
  }

  public long getVersion() {
    return version;
  }

  /** Podmioty dotknięte incydentem poza organizacją i projektem, których dotyczy zgłoszenie. */
  public Set<IncidentAffected> getAffected() {
    return Collections.unmodifiableSet(affected);
  }

  /** Rodzaje danych, których dotyczy wyciek; należą do szczegółów (R-INC-8). */
  public Set<LeakedData> getLeakedData() {
    return leakedData;
  }

  public String getLeakedDataNote() {
    return leakedDataNote;
  }

  public Set<Category> getCategories() {
    return Collections.unmodifiableSet(categories);
  }
}
