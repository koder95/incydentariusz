package pl.koder95.incydentariusz.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.testcontainers.junit.jupiter.Testcontainers;
import pl.koder95.incydentariusz.PostgresTestcontainersConfiguration;
import pl.koder95.incydentariusz.TestData;
import pl.koder95.incydentariusz.common.RuleViolationException;

@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
@RecordApplicationEvents
class PasswordResetServiceIT {

  private static final String OLD = "dawne-haslo-123";
  private static final String NEW = "nowe-haslo-12345";

  @Autowired PasswordResetService resets;
  @Autowired AccountService accounts;
  @Autowired AppUserRepository users;
  @Autowired PasswordEncoder encoder;
  @Autowired JdbcClient jdbc;
  @Autowired ApplicationEvents events;

  @Test
  void linkSetsPasswordOnce() {
    AppUser user = account(true);
    resets.request(" " + user.getEmail().toUpperCase() + " ");
    String token = token(user);
    assertThat(stored(user)).doesNotContain(token);
    assertThat(resets.isValid(token)).isTrue();

    assertThatThrownBy(() -> resets.reset(token, "krotkie"))
        .isInstanceOf(RuleViolationException.class);
    assertThat(resets.reset(token, NEW)).isPresent();

    AppUser changed = users.findById(user.getId()).orElseThrow();
    assertThat(encoder.matches(NEW, changed.getPasswordHash())).isTrue();
    assertThat(changed.getCredentialsChangedAt()).isNotNull();
    assertThat(changed.isEmailVerified()).isTrue();
    assertThat(mails(user)).last().asString().contains("Zmieniono hasło");

    assertThat(resets.isValid(token)).isFalse();
    assertThat(resets.reset(token, "kolejne-haslo-1")).isEmpty();
  }

  @Test
  void expiredAndUnknownLinksDoNothing() {
    AppUser user = account(true);
    resets.request(user.getEmail());
    String token = token(user);
    jdbc.sql("update password_reset set expires_at = now() - interval '1 second'").update();
    assertThat(resets.isValid(token)).isFalse();
    assertThat(resets.reset(token, NEW)).isEmpty();
    for (String unknown : new String[] {null, "", "nieznany", "x".repeat(200)}) {
      assertThat(resets.isValid(unknown)).isFalse();
      assertThat(resets.reset(unknown, NEW)).isEmpty();
    }
    assertThat(encoder.matches(OLD, reload(user).getPasswordHash())).isTrue();
  }

  @Test
  void nextLinkReplacesPreviousAfterFiveMinutes() {
    AppUser user = account(true);
    resets.request(user.getEmail());
    resets.request(user.getEmail());
    assertThat(mails(user)).hasSize(1);
    String first = token(user);

    jdbc.sql("update password_reset set created_at = created_at - interval '5 minutes'").update();
    resets.request(user.getEmail());
    assertThat(mails(user)).hasSize(2);
    assertThat(resets.isValid(first)).isFalse();
    assertThat(resets.isValid(token(user))).isTrue();
  }

  @Test
  void accountsWithoutPasswordOrDisabledGetNoLink() {
    // Tak wygląda konto właściciela serwisu u informatora.
    AppUser passwordless = account(false);
    AppUser disabled = account(true);
    accounts.setEnabled(disabled.getId(), false, null);
    resets.request(passwordless.getEmail());
    resets.request(disabled.getEmail());
    resets.request("nikt@example.test");
    resets.request(null);
    assertThat(mails(passwordless)).isEmpty();
    assertThat(mails(disabled)).isEmpty();
  }

  @Test
  void disablingAccountStopsItsLink() {
    AppUser user = account(true);
    resets.request(user.getEmail());
    accounts.setEnabled(user.getId(), false, null);
    assertThat(resets.reset(token(user), NEW)).isEmpty();
    assertThat(encoder.matches(OLD, reload(user).getPasswordHash())).isTrue();
  }

  private AppUser account(boolean password) {
    AppUser user =
        new AppUser(
            TestData.uniqueSlug() + "@example.test", "Czytelnik", Role.READER, Instant.now());
    if (password) {
      user.changePasswordHash(encoder.encode(OLD));
    }
    return users.save(user);
  }

  private AppUser reload(AppUser user) {
    return users.findById(user.getId()).orElseThrow();
  }

  private String stored(AppUser user) {
    return jdbc.sql("select token_hash from password_reset where user_id = :id")
        .param("id", user.getId())
        .query(String.class)
        .single();
  }

  private List<String> mails(AppUser user) {
    return events.stream(AccountMail.class)
        .filter(m -> m.email().equals(user.getEmail()))
        .map(m -> m.subject() + "\n" + m.text())
        .toList();
  }

  private String token(AppUser user) {
    String text = mails(user).getLast();
    return text.substring(text.indexOf("token=") + 6).lines().findFirst().orElseThrow();
  }
}
