package pl.koder95.incydentariusz.user;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.RuleViolationException;

/**
 * Ustawianie nowego hasła jednorazowym linkiem z e-maila (R-AUTH-11).
 *
 * <p>Prośba nie zdradza, czy konto istnieje. Konto bez hasła jest pomijane: u informatora takie
 * jest konto właściciela serwisu i link dałby mu dostęp do cudzej instancji.
 */
@Service
@Transactional
public class PasswordResetService {

  /** Ważność linku. */
  static final Duration LINK_VALIDITY = Duration.ofHours(1);

  /** Najkrótszy odstęp między kolejnymi e-mailami na ten sam adres. */
  static final Duration RESEND_INTERVAL = Duration.ofMinutes(5);

  private final AppUserRepository users;
  private final JdbcClient jdbc;
  private final PasswordEncoder passwordEncoder;
  private final ApplicationEventPublisher events;
  private final IncydentariuszProperties properties;
  private final Clock clock;

  PasswordResetService(
      AppUserRepository users,
      JdbcClient jdbc,
      PasswordEncoder passwordEncoder,
      ApplicationEventPublisher events,
      IncydentariuszProperties properties,
      Clock clock) {
    this.users = users;
    this.jdbc = jdbc;
    this.passwordEncoder = passwordEncoder;
    this.events = events;
    this.properties = properties;
    this.clock = clock;
  }

  /** Wysyła link, jeśli konto istnieje, jest włączone i ma hasło. */
  public void request(String email) {
    if (email == null) {
      return;
    }
    users
        .findByEmail(email.strip().toLowerCase(Locale.ROOT))
        .filter(user -> user.isEnabled() && user.getPasswordHash() != null)
        .ifPresent(this::sendLink);
  }

  private void sendLink(AppUser user) {
    String token = OneTimeTokens.create();
    Instant now = clock.instant();
    int saved =
        jdbc.sql(
                """
                insert into password_reset (user_id, token_hash, created_at, expires_at)
                values (:user, :hash, :now, :expires)
                on conflict (user_id) do update set token_hash = excluded.token_hash,
                  created_at = excluded.created_at, expires_at = excluded.expires_at
                where password_reset.created_at <= :resend
                """)
            .param("user", user.getId())
            .param("hash", OneTimeTokens.hash(token))
            .param("now", Timestamp.from(now))
            .param("expires", Timestamp.from(now.plus(LINK_VALIDITY)))
            .param("resend", Timestamp.from(now.minus(RESEND_INTERVAL)))
            .update();
    if (saved == 0) {
      return;
    }
    events.publishEvent(
        new AccountMail(
            user.getEmail(),
            "Ustaw nowe hasło w Incydentariuszu",
            """
            Cześć, %s!

            Aby ustawić nowe hasło, otwórz link (ważny godzinę, działa raz):

            %s

            Jeśli to nie Ty prosisz o zmianę hasła, zignoruj tę wiadomość. Hasło się nie zmieni.
            """
                .formatted(
                    user.getDisplayName(),
                    properties.baseUrl() + "/password/reset?token=" + token)));
  }

  /** Czy link nadal działa. */
  @Transactional(readOnly = true)
  public boolean isValid(String token) {
    return isWellFormed(token)
        && jdbc.sql(
                    "select count(*) from password_reset where token_hash = :hash and expires_at > :now")
                .param("hash", OneTimeTokens.hash(token))
                .param("now", Timestamp.from(clock.instant()))
                .query(Integer.class)
                .single()
            > 0;
  }

  /**
   * Ustawia hasło i zużywa link. Kończy wszystkie sesje konta, a że link dotarł na adres konta,
   * potwierdza też ten adres. Drugi składnik logowania zostaje bez zmian.
   *
   * @return konto albo puste, gdy link jest nieznany, zużyty lub wygasł
   * @throws RuleViolationException gdy hasło nie spełnia wymagań; link nadal działa
   */
  public Optional<AppUser> reset(String token, String password) {
    if (!PasswordRules.isAcceptable(password)) {
      throw new RuleViolationException(PasswordRules.DESCRIPTION);
    }
    if (!isWellFormed(token)) {
      return Optional.empty();
    }
    Instant now = clock.instant();
    // Usunięcie z odczytem w jednym poleceniu: równoczesne użycie linku uda się tylko raz.
    Optional<AppUser> account =
        jdbc.sql(
                """
                delete from password_reset where token_hash = :hash and expires_at > :now
                returning user_id
                """)
            .param("hash", OneTimeTokens.hash(token))
            .param("now", Timestamp.from(now))
            .query(Long.class)
            .optional()
            .flatMap(users::findById)
            .filter(AppUser::isEnabled);
    account.ifPresent(user -> {
      user.changePasswordHash(passwordEncoder.encode(password));
      user.endSessions(now);
      user.verifyEmail(now);
      events.publishEvent(
          new AccountMail(
              user.getEmail(),
              "Zmieniono hasło w Incydentariuszu",
              """
              Cześć, %s!

              Hasło do Twojego konta zostało zmienione, a wszystkie sesje zakończone.

              Jeśli to nie Ty, od razu ustaw nowe hasło: %s
              """
                  .formatted(user.getDisplayName(), properties.baseUrl() + "/password/forgot")));
    });
    return account;
  }

  private static boolean isWellFormed(String token) {
    return token != null && !token.isBlank() && token.length() <= 100;
  }
}
