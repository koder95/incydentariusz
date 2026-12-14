package pl.koder95.incydentariusz.user;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.RuleViolationException;

/**
 * Rejestracja kont czytelników z potwierdzeniem adresu e-mail.
 *
 * <p>Wynik rejestracji nie zdradza, czy adres ma już konto. Ponowna rejestracja niepotwierdzonego
 * adresu wysyła nowy link, ale nie zmienia hasła ani nazwy: inaczej ktoś mógłby podmienić hasło
 * cudzego konta, zanim właściciel adresu kliknie link.
 */
@Service
@Transactional
public class RegistrationService {

  /** Ważność linku potwierdzającego. */
  static final Duration LINK_VALIDITY = Duration.ofHours(24);

  /** Najkrótszy odstęp między kolejnymi e-mailami na ten sam adres. */
  static final Duration RESEND_INTERVAL = Duration.ofMinutes(5);

  private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
  private static final SecureRandom RANDOM = new SecureRandom();

  private final AppUserRepository users;
  private final EmailVerificationRepository verifications;
  private final PasswordEncoder passwordEncoder;
  private final ApplicationEventPublisher events;
  private final IncydentariuszProperties properties;
  private final Clock clock;

  RegistrationService(
      AppUserRepository users,
      EmailVerificationRepository verifications,
      PasswordEncoder passwordEncoder,
      ApplicationEventPublisher events,
      IncydentariuszProperties properties,
      Clock clock) {
    this.users = users;
    this.verifications = verifications;
    this.passwordEncoder = passwordEncoder;
    this.events = events;
    this.properties = properties;
    this.clock = clock;
  }

  /**
   * Zakłada konto czytelnika i wysyła link potwierdzający.
   *
   * @throws RuleViolationException gdy adres, nazwa lub hasło są niepoprawne
   */
  public void register(String email, String displayName, String password) {
    String address = email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
    if (address.length() > 254 || !EMAIL.matcher(address).matches()) {
      throw new RuleViolationException("Podaj poprawny adres e-mail.");
    }
    String name = displayName == null ? "" : displayName.strip();
    if (name.length() < 2 || name.length() > 100) {
      throw new RuleViolationException("Nazwa wyświetlana musi mieć od 2 do 100 znaków.");
    }
    if (!PasswordRules.isAcceptable(password)) {
      throw new RuleViolationException(PasswordRules.DESCRIPTION);
    }
    Optional<AppUser> existing = users.findByEmail(address);
    if (existing.isPresent()) {
      AppUser user = existing.get();
      if (!user.isEmailVerified() && !recentlySent(user)) {
        sendLink(user);
      }
      return;
    }
    AppUser user = new AppUser(address, name, Role.READER, clock.instant());
    user.changePasswordHash(passwordEncoder.encode(password));
    sendLink(users.save(user));
  }

  /**
   * Potwierdza adres na podstawie tokenu z linku.
   *
   * @return potwierdzone konto albo puste, gdy link jest nieznany lub wygasł
   */
  public Optional<AppUser> confirm(String token) {
    if (token == null || token.isBlank() || token.length() > 100) {
      return Optional.empty();
    }
    Optional<EmailVerification> verification = verifications.findByTokenHash(hash(token));
    if (verification.isEmpty() || verification.get().getExpiresAt().isBefore(clock.instant())) {
      return Optional.empty();
    }
    AppUser user = verification.get().getUser();
    user.verifyEmail(clock.instant());
    verifications.deleteByUserId(user.getId());
    return Optional.of(user);
  }

  private boolean recentlySent(AppUser user) {
    return verifications
        .findFirstByUserIdOrderByCreatedAtDesc(user.getId())
        .map(v -> v.getCreatedAt().isAfter(clock.instant().minus(RESEND_INTERVAL)))
        .orElse(false);
  }

  private void sendLink(AppUser user) {
    byte[] bytes = new byte[32];
    RANDOM.nextBytes(bytes);
    String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    Instant now = clock.instant();
    verifications.deleteByUserId(user.getId());
    verifications.save(new EmailVerification(hash(token), user, now, now.plus(LINK_VALIDITY)));
    events.publishEvent(
        new VerificationMailRequested(
            user.getEmail(),
            user.getDisplayName(),
            properties.baseUrl() + "/register/confirm?token=" + token));
  }

  static String hash(String token) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
