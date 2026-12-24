package pl.koder95.incydentariusz.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import pl.koder95.incydentariusz.subscription.NotificationChannel;

/** Konto użytkownika serwisu. */
@Entity
@Table(name = "app_user")
public class AppUser {

  /** Adres właściciela serwisu: stały, taki sam w każdej instancji. */
  public static final String SERVICE_OWNER_EMAIL = "kontakt@koder95.pl";

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, length = 254)
  private String email;

  @Column(name = "display_name", nullable = false, length = 100)
  private String displayName;

  @Column(name = "password_hash", length = 100)
  private String passwordHash;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private Role role;

  /** Czy to konto właściciela serwisu (najwyżej jedno). */
  @Column(name = "service_owner", nullable = false)
  private boolean serviceOwner;

  @Column(name = "email_verified_at")
  private Instant emailVerifiedAt;

  @Enumerated(EnumType.STRING)
  @Column(name = "notification_channel", nullable = false, length = 16)
  private NotificationChannel notificationChannel = NotificationChannel.IN_APP;

  @Column(nullable = false)
  private boolean enabled = true;

  /** Sesje rozpoczęte przed tą chwilą są nieważne. */
  @Column(name = "credentials_changed_at")
  private Instant credentialsChangedAt;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  protected AppUser() {}

  public AppUser(String email, String displayName, Role role, Instant createdAt) {
    this.email = Objects.requireNonNull(email).strip().toLowerCase(Locale.ROOT);
    this.displayName = Objects.requireNonNull(displayName);
    this.role = Objects.requireNonNull(role);
    this.createdAt = Objects.requireNonNull(createdAt);
  }

  /** Oznacza konto jako konto właściciela serwisu i nadaje mu rolę administratora. */
  public void makeServiceOwner() {
    this.serviceOwner = true;
    this.role = Role.ADMIN;
  }

  /** Potwierdza adres e-mail (od tej chwili konto może się logować). */
  public void verifyEmail(Instant at) {
    if (emailVerifiedAt == null) {
      emailVerifiedAt = Objects.requireNonNull(at);
    }
  }

  /** Ustawia skrót hasła (nigdy hasło jawne). */
  public void changePasswordHash(String passwordHash) {
    this.passwordHash = Objects.requireNonNull(passwordHash);
  }

  /** Unieważnia sesje rozpoczęte przed podaną chwilą. */
  void endSessions(Instant now) {
    this.credentialsChangedAt = Objects.requireNonNull(now);
  }

  public Instant getCredentialsChangedAt() {
    return credentialsChangedAt;
  }

  /** Nadaje kontu rolę administratora instancji. */
  public void makeAdministrator() {
    this.role = Role.ADMIN;
  }

  public Long getId() {
    return id;
  }

  public String getEmail() {
    return email;
  }

  /** Domyślny kanał nowych subskrypcji. */
  public NotificationChannel getNotificationChannel() {
    return notificationChannel;
  }

  /**
   * Zmienia domyślny kanał nowych subskrypcji (istniejące zachowują swój).
   *
   * @param channel kanał
   */
  public void changeNotificationChannel(NotificationChannel channel) {
    this.notificationChannel = java.util.Objects.requireNonNull(channel);
  }

  public String getDisplayName() {
    return displayName;
  }

  public String getPasswordHash() {
    return passwordHash;
  }

  public Role getRole() {
    return role;
  }

  public boolean isServiceOwner() {
    return serviceOwner;
  }

  public boolean isEmailVerified() {
    return emailVerifiedAt != null;
  }

  public Instant getEmailVerifiedAt() {
    return emailVerifiedAt;
  }

  /** Włącza albo wyłącza konto. */
  void changeEnabled(boolean enabled) {
    this.enabled = enabled;
  }

  public boolean isEnabled() {
    return enabled;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
