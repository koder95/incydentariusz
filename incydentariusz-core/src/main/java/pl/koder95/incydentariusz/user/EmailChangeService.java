package pl.koder95.incydentariusz.user;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.RuleViolationException;

/**
 * Zmiana adresu e-mail potwierdzana linkiem wysłanym na nowy adres (R-LAW-4). Nie zdradza, że nowy
 * adres ma już konto: wtedy po prostu nic nie wysyła.
 */
@Service
@Transactional
public class EmailChangeService {

  static final Duration LINK_VALIDITY = Duration.ofHours(24);
  static final Duration RESEND_INTERVAL = Duration.ofMinutes(5);

  private final AppUserRepository users;
  private final JdbcClient jdbc;
  private final ApplicationEventPublisher events;
  private final IncydentariuszProperties properties;
  private final Clock clock;

  EmailChangeService(
      AppUserRepository users,
      JdbcClient jdbc,
      ApplicationEventPublisher events,
      IncydentariuszProperties properties,
      Clock clock) {
    this.users = users;
    this.jdbc = jdbc;
    this.events = events;
    this.properties = properties;
    this.clock = clock;
  }

  /**
   * Wysyła link na nowy adres, najwyżej raz na 5 minut.
   *
   * @throws RuleViolationException gdy adres jest niepoprawny albo to konto administratora, którego
   *     adres ustala konfiguracja serwisu
   */
  public void request(AppUser user, String email) {
    if (user.getRole() == Role.ADMIN) {
      throw new RuleViolationException("Adres konta administratora ustala konfiguracja serwisu.");
    }
    String address = RegistrationService.checkEmail(email);
    if (address.equals(user.getEmail())) {
      throw new RuleViolationException("To jest obecny adres konta.");
    }
    String token = OneTimeTokens.create();
    Instant now = clock.instant();
    int saved =
        jdbc.sql(
                """
                insert into email_change (user_id, new_email, token_hash, created_at, expires_at)
                values (:user, :email, :hash, :now, :expires)
                on conflict (user_id) do update set new_email = excluded.new_email,
                  token_hash = excluded.token_hash, created_at = excluded.created_at,
                  expires_at = excluded.expires_at
                where email_change.created_at <= :resend
                """)
            .param("user", user.getId())
            .param("email", address)
            .param("hash", OneTimeTokens.hash(token))
            .param("now", Timestamp.from(now))
            .param("expires", Timestamp.from(now.plus(LINK_VALIDITY)))
            .param("resend", Timestamp.from(now.minus(RESEND_INTERVAL)))
            .update();
    if (saved == 0) {
      throw new RuleViolationException("Link był wysłany przed chwilą. Spróbuj za 5 minut.");
    }
    if (users.findByEmail(address).isEmpty()) {
      events.publishEvent(
          new AccountMail(
              address,
              "Potwierdź nowy adres w Incydentariuszu",
              """
              Cześć!

              Aby przenieść konto w Incydentariuszu na ten adres, otwórz link (ważny 24 godziny):

              %s

              Jeśli to nie Ty prosisz o zmianę, zignoruj tę wiadomość.
              """
                  .formatted(properties.baseUrl() + "/email/confirm?token=" + token)));
    }
  }

  /**
   * Zmienia adres i kończy sesje konta.
   *
   * @return czy link był ważny, a adres nadal wolny
   */
  public boolean confirm(String token) {
    if (token == null || token.isBlank() || token.length() > 100) {
      return false;
    }
    Instant now = clock.instant();
    Optional<Change> change =
        jdbc.sql(
                """
                delete from email_change where token_hash = :hash and expires_at > :now
                returning user_id, new_email
                """)
            .param("hash", OneTimeTokens.hash(token))
            .param("now", Timestamp.from(now))
            .query((row, n) -> new Change(row.getLong(1), row.getString(2)))
            .optional();
    if (change.isEmpty() || users.findByEmail(change.get().email()).isPresent()) {
      return false;
    }
    AppUser user = users.findById(change.get().userId()).filter(AppUser::isEnabled).orElse(null);
    if (user == null) {
      return false;
    }
    String previous = user.getEmail();
    user.changeEmail(change.get().email(), now);
    users.flush();
    // Link do hasła wysłany na dawny adres dawałby jego posiadaczowi dostęp do konta.
    jdbc.sql("delete from password_reset where user_id = :id").param("id", user.getId()).update();
    events.publishEvent(
        new AccountMail(
            previous,
            "Zmieniono adres konta w Incydentariuszu",
            """
            Cześć, %s!

            Twoje konto ma od teraz inny adres e-mail, a wszystkie sesje są zakończone.

            Jeśli to nie Ty, od razu napisz do prowadzących serwis: %s
            """
                .formatted(user.getDisplayName(), properties.baseUrl() + "/contact")));
    return true;
  }

  private record Change(long userId, String email) {}
}
