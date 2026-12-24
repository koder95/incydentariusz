package pl.koder95.incydentariusz.user;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;

/**
 * Dobrowolny drugi składnik logowania: kody z aplikacji uwierzytelniającej i jednorazowe kody
 * zapasowe (R-AUTH-12). Limit prób pilnuje warstwa web.
 */
@Service
@Transactional
public class TotpService {

  static final int RECOVERY_CODES = 10;

  private static final String WRONG_CODE =
      "Kod nie pasuje albo był już użyty. Wpisz bieżący kod i sprawdź, czy zegar telefonu jest"
          + " ustawiony automatycznie.";

  private final AppUserRepository users;
  private final JdbcClient jdbc;
  private final TotpSecrets secrets;
  private final ApplicationEventPublisher events;
  private final IncydentariuszProperties properties;
  private final Clock clock;

  TotpService(
      AppUserRepository users,
      JdbcClient jdbc,
      TotpSecrets secrets,
      ApplicationEventPublisher events,
      IncydentariuszProperties properties,
      Clock clock) {
    this.users = users;
    this.jdbc = jdbc;
    this.secrets = secrets;
    this.events = events;
    this.properties = properties;
    this.clock = clock;
  }

  /** Czy serwis ma klucz do szyfrowania sekretów; bez niego nie da się włączyć kodów. */
  public boolean isAvailable() {
    return secrets.isAvailable();
  }

  @Transactional(readOnly = true)
  public boolean isEnabled(AppUser user) {
    return jdbc.sql("select count(*) from user_totp where user_id = :id")
            .param("id", user.getId())
            .query(Integer.class)
            .single()
        > 0;
  }

  /** Identyfikatory kont z włączonymi kodami. */
  @Transactional(readOnly = true)
  public Set<Long> enabledAccounts() {
    return new HashSet<>(jdbc.sql("select user_id from user_totp").query(Long.class).list());
  }

  /** Liczba niewykorzystanych kodów zapasowych. */
  @Transactional(readOnly = true)
  public int remainingRecoveryCodes(AppUser user) {
    return jdbc.sql("select count(*) from user_recovery_code where user_id = :id")
        .param("id", user.getId())
        .query(Integer.class)
        .single();
  }

  /** Nowy sekret w Base32 (160 bitów); zaczyna działać dopiero po {@link #enable}. */
  public String newSecret() {
    return TotpCodes.toBase32(OneTimeTokens.randomBytes(20));
  }

  /**
   * Adres do kodu QR. Wydawca zawiera domenę, bo ta sama osoba może mieć konta w centrali i u
   * informatora.
   */
  public String provisioningUri(AppUser user, String secret) {
    String issuer = encode("Incydentariusz (" + URI.create(properties.baseUrl()).getHost() + ")");
    return "otpauth://totp/%s:%s?secret=%s&issuer=%s&algorithm=SHA1&digits=%d&period=%d"
        .formatted(
            issuer,
            encode(user.getEmail()),
            secret,
            issuer,
            TotpCodes.DIGITS,
            TotpCodes.PERIOD_SECONDS);
  }

  /**
   * Włącza kody, gdy podany kod potwierdza, że aplikacja zna sekret.
   *
   * @return kody zapasowe, do pokazania tylko raz
   * @throws RuleViolationException gdy kod nie pasuje, kody są już włączone albo to konto
   *     właściciela serwisu, które używa klucza dostępu (R-AUTH-9)
   */
  public List<String> enable(AppUser user, String secret, String code) {
    if (user.isServiceOwner()) {
      throw new RuleViolationException("Konto właściciela serwisu używa klucza dostępu.");
    }
    if (!isAvailable()) {
      throw new RuleViolationException("Ten serwis nie ma jeszcze klucza do weryfikacji kodem.");
    }
    OptionalLong step =
        TotpCodes.matchingStep(TotpCodes.fromBase32(secret), normalize(code), clock.instant());
    if (step.isEmpty()) {
      throw new RuleViolationException(WRONG_CODE);
    }
    int added =
        jdbc.sql(
                """
                insert into user_totp (user_id, encrypted_secret, last_used_step, created_at)
                values (:id, :secret, :step, :now) on conflict (user_id) do nothing
                """)
            .param("id", user.getId())
            .param("secret", secrets.encrypt(user.getId(), secret))
            .param("step", step.getAsLong())
            .param("now", Timestamp.from(clock.instant()))
            .update();
    if (added == 0) {
      throw new RuleViolationException("Weryfikacja kodem jest już włączona.");
    }
    announce(user, "Włączono weryfikację kodem", "Logowanie wymaga teraz także kodu z aplikacji.");
    return replaceRecoveryCodes(user);
  }

  /**
   * Sprawdza kod z aplikacji albo kod zapasowy i go zużywa.
   *
   * @return czy kod jest poprawny i nie był jeszcze użyty
   */
  public boolean verify(AppUser user, String code) {
    String given = normalize(code);
    if (given.length() != TotpCodes.DIGITS) {
      return jdbc.sql("delete from user_recovery_code where user_id = :id and code_hash = :hash")
              .param("id", user.getId())
              .param("hash", OneTimeTokens.hash(given))
              .update()
          == 1;
    }
    OptionalLong step =
        jdbc.sql("select encrypted_secret from user_totp where user_id = :id")
            .param("id", user.getId())
            .query(String.class)
            .optional()
            .flatMap(s -> secrets.decrypt(user.getId(), s))
            .map(s -> TotpCodes.matchingStep(TotpCodes.fromBase32(s), given, clock.instant()))
            .orElse(OptionalLong.empty());
    // Warunek w bazie, żeby dwa równoczesne żądania nie użyły tego samego kodu.
    return step.isPresent()
        && jdbc.sql(
                    """
                    update user_totp set last_used_step = :step
                    where user_id = :id and last_used_step < :step
                    """)
                .param("id", user.getId())
                .param("step", step.getAsLong())
                .update()
            == 1;
  }

  /**
   * Zastępuje wszystkie kody zapasowe nowymi.
   *
   * @throws RuleViolationException gdy kod jest niepoprawny
   */
  public List<String> renewRecoveryCodes(AppUser user, String code) {
    requireCode(user, code);
    return replaceRecoveryCodes(user);
  }

  /**
   * Wyłącza weryfikację kodem na własnym koncie.
   *
   * @throws RuleViolationException gdy kod jest niepoprawny
   */
  public void disable(AppUser user, String code) {
    requireCode(user, code);
    remove(user, "Od teraz do logowania wystarczy hasło.");
  }

  /**
   * Wyłącza weryfikację osobie, która straciła telefon i kody zapasowe. Wywołuje administrator.
   *
   * @return konto
   * @throws RuleViolationException przy próbie użycia na własnym koncie, bo omijałoby to kod
   */
  public AppUser disableFor(long userId, AppUser administrator) {
    AppUser user =
        users
            .findById(userId)
            .orElseThrow(() -> new ResourceNotFoundException("Nie ma takiego konta."));
    if (user.getId().equals(administrator.getId())) {
      throw new RuleViolationException("Własną weryfikację wyłącz w ustawieniach konta.");
    }
    remove(user, "Zrobiła to administracja serwisu. Do logowania wystarczy teraz hasło.");
    return user;
  }

  private void remove(AppUser user, String explanation) {
    int removed =
        jdbc.sql("delete from user_totp where user_id = :id").param("id", user.getId()).update();
    if (removed > 0) {
      announce(user, "Wyłączono weryfikację kodem", explanation);
    }
  }

  private void requireCode(AppUser user, String code) {
    if (!verify(user, code)) {
      throw new RuleViolationException(WRONG_CODE);
    }
  }

  private List<String> replaceRecoveryCodes(AppUser user) {
    jdbc.sql("delete from user_recovery_code where user_id = :id")
        .param("id", user.getId())
        .update();
    List<String> codes =
        Stream.generate(() -> TotpCodes.toBase32(OneTimeTokens.randomBytes(10)))
            .limit(RECOVERY_CODES)
            .toList();
    for (String code : codes) {
      jdbc.sql("insert into user_recovery_code (user_id, code_hash) values (:id, :hash)")
          .param("id", user.getId())
          .param("hash", OneTimeTokens.hash(code))
          .update();
    }
    return codes.stream().map(c -> c.replaceAll("(.{4})(?!$)", "$1-")).toList();
  }

  private void announce(AppUser user, String subject, String explanation) {
    events.publishEvent(
        new AccountMail(
            user.getEmail(),
            subject + " w Incydentariuszu",
            """
            Cześć, %s!

            %s dla Twojego konta. %s

            Jeśli to nie Ty, zmień hasło: %s
            """
                .formatted(
                    user.getDisplayName(),
                    subject,
                    explanation,
                    properties.baseUrl() + "/password/forgot")));
  }

  /** Kod bez odstępów i myślników, które aplikacje i kody zapasowe dodają dla czytelności. */
  private static String normalize(String code) {
    return code == null ? "" : code.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
  }

  private static String encode(String text) {
    return URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20");
  }
}
