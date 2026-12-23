package pl.koder95.incydentariusz.federation;

import jakarta.persistence.Column;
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
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import pl.koder95.incydentariusz.organization.Organization;

/** Informator zarejestrowany w centrali (R-FED-2). */
@Entity
@Table(name = "informant")
public class Informant {

  /** Ostatni numer puli zarezerwowanej dla {@link #RESERVED_OPERATOR} (R-FED-3). */
  public static final int LAST_RESERVED_NUMBER = 10;

  /** Slug organizacji, której informatorzy mogą dostać numer z zarezerwowanej puli. */
  public static final String RESERVED_OPERATOR = "kdr";

  static final int LAST_NUMBER = 9999;

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, updatable = false)
  private int number;

  @Column(nullable = false, length = 200)
  private String name;

  @Column(name = "base_url", nullable = false, length = 500)
  private String baseUrl;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "operator_id", nullable = false, updatable = false)
  private Organization operator;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private InformantStatus status = InformantStatus.PENDING;

  @Column(name = "token_hash", length = 64)
  private String tokenHash;

  @Column(name = "token_issued_at")
  private Instant tokenIssuedAt;

  // Zapisuje IncidentReception jednym poleceniem, bez blokowania całego wiersza na czas edycji.
  @Column(name = "last_sync_at", insertable = false, updatable = false)
  private Instant lastSyncAt;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @ManyToMany(fetch = FetchType.LAZY)
  @JoinTable(
      name = "informant_organization",
      joinColumns = @JoinColumn(name = "informant_id"),
      inverseJoinColumns = @JoinColumn(name = "organization_id"))
  private Set<Organization> organizations = new LinkedHashSet<>();

  protected Informant() {}

  Informant(int number, Organization operator, Instant now) {
    this.number = number;
    this.operator = Objects.requireNonNull(operator);
    this.createdAt = Objects.requireNonNull(now);
  }

  /** Numer w postaci {@code INF-NNNN}. */
  static String code(int number) {
    return "INF-%04d".formatted(number);
  }

  void describe(String name, String baseUrl) {
    this.name = name;
    this.baseUrl = baseUrl;
  }

  void changeStatus(InformantStatus status) {
    this.status = status;
  }

  void issueToken(String hash, Instant now) {
    this.tokenHash = hash;
    this.tokenIssuedAt = now;
  }

  void revokeToken() {
    this.tokenHash = null;
    this.tokenIssuedAt = null;
  }

  void assign(Organization organization) {
    organizations.add(organization);
  }

  /** Zdejmuje przypisanie; {@code false}, gdy go nie było. */
  boolean unassign(Organization organization) {
    return organizations.removeIf(o -> o.getId().equals(organization.getId()));
  }

  public Long getId() {
    return id;
  }

  public String getCode() {
    return code(number);
  }

  /** Czy numer pochodzi z zarezerwowanej puli. */
  public boolean hasReservedNumber() {
    return number <= LAST_RESERVED_NUMBER;
  }

  public String getName() {
    return name;
  }

  /** Adres instancji bez ukośnika na końcu. */
  public String getBaseUrl() {
    return baseUrl;
  }

  /** Organizacja, która prowadzi instancję. */
  public Organization getOperator() {
    return operator;
  }

  public InformantStatus getStatus() {
    return status;
  }

  /** Kiedy wydano ważny token; {@code null} po unieważnieniu. */
  public Instant getTokenIssuedAt() {
    return tokenIssuedAt;
  }

  /** Ostatnie zgłoszenie się informatora albo {@code null}. */
  public Instant getLastSyncAt() {
    return lastSyncAt;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  /** Organizacje, których incydenty prowadzi informator, alfabetycznie. */
  public List<Organization> getOrganizations() {
    return organizations.stream().sorted(Comparator.comparing(Organization::getName)).toList();
  }
}
