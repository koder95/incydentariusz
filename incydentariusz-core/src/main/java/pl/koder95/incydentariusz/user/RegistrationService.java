package pl.koder95.incydentariusz.user;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.LegalProperties;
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

  /** Komunikat, gdy operator nie podał jeszcze swoich danych. */
  public static final String CLOSED =
      "Zakładanie kont jest wstrzymane, dopóki prowadzący serwis nie poda swoich danych.";

  private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

  private final AppUserRepository users;
  private final EmailVerificationRepository verifications;
  private final PasswordEncoder passwordEncoder;
  private final ApplicationEventPublisher events;
  private final IncydentariuszProperties properties;
  private final LegalProperties legal;
  private final Clock clock;

  RegistrationService(
      AppUserRepository users,
      EmailVerificationRepository verifications,
      PasswordEncoder passwordEncoder,
      ApplicationEventPublisher events,
      IncydentariuszProperties properties,
      LegalProperties legal,
      Clock clock) {
    this.users = users;
    this.verifications = verifications;
    this.passwordEncoder = passwordEncoder;
    this.events = events;
    this.properties = properties;
    this.legal = legal;
    this.clock = clock;
  }

  /**
   * Zakłada konto czytelnika i wysyła link potwierdzający.
   *
   * @param termsAccepted czy osoba potwierdziła wiek i zaakceptowała bieżący regulamin
   * @throws RuleViolationException gdy adres, nazwa lub hasło są niepoprawne, nie zaakceptowano
   *     regulaminu albo operator nie podał swoich danych
   */
  public void register(String email, String displayName, String password, boolean termsAccepted) {
    if (!legal.allowsRegistration()) {
      throw new RuleViolationException(CLOSED);
    }
    String address = checkEmail(email);
    String name = checkName(displayName);
    if (!PasswordRules.isAcceptable(password)) {
      throw new RuleViolationException(PasswordRules.DESCRIPTION);
    }
    if (!termsAccepted) {
      throw new RuleViolationException(
          "Potwierdź wiek i zaakceptuj regulamin: bez tego nie można założyć konta.");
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
    user.acceptTerms(legal.termsVersion(), clock.instant());
    sendLink(users.save(user));
  }

  /** Adres bez odstępów i wielkich liter; niepoprawny jest odrzucany. */
  public static String checkEmail(String email) {
    String address = email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
    if (address.length() > 254 || !EMAIL.matcher(address).matches()) {
      throw new RuleViolationException("Podaj poprawny adres e-mail.");
    }
    return address;
  }

  /** Nazwa bez skrajnych odstępów; za krótka albo za długa jest odrzucana. */
  static String checkName(String displayName) {
    String name = displayName == null ? "" : displayName.strip();
    if (name.length() < 2 || name.length() > 100) {
      throw new RuleViolationException("Nazwa wyświetlana musi mieć od 2 do 100 znaków.");
    }
    return name;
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
    Optional<EmailVerification> verification =
        verifications.findByTokenHash(OneTimeTokens.hash(token));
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
    String token = OneTimeTokens.create();
    Instant now = clock.instant();
    verifications.deleteByUserId(user.getId());
    verifications.save(
        new EmailVerification(OneTimeTokens.hash(token), user, now, now.plus(LINK_VALIDITY)));
    events.publishEvent(
        new VerificationMailRequested(
            user.getEmail(),
            user.getDisplayName(),
            properties.baseUrl() + "/register/confirm?token=" + token));
  }
}
