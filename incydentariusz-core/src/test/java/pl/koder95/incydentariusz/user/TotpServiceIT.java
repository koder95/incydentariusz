package pl.koder95.incydentariusz.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;
import pl.koder95.incydentariusz.PostgresTestcontainersConfiguration;
import pl.koder95.incydentariusz.TestData;
import pl.koder95.incydentariusz.common.RuleViolationException;

@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class TotpServiceIT {

  @Autowired TotpService totp;
  @Autowired TotpSecrets secrets;
  @Autowired AppUserRepository users;
  @Autowired JdbcClient jdbc;

  @Test
  void codeWorksOnceAndOnlyForItsAccount() {
    AppUser user = account();
    AppUser other = account();
    String secret = enable(user);
    enable(other);

    String code = current(secret);
    assertThat(totp.verify(other, code)).isFalse();
    assertThat(totp.verify(user, code.substring(0, 3) + " " + code.substring(3))).isTrue();
    assertThat(totp.verify(user, code)).isFalse();
    assertThat(totp.verify(user, "")).isFalse();
    assertThat(totp.verify(user, null)).isFalse();
  }

  @Test
  void enrollmentNeedsMatchingCodeAndHappensOnce() {
    AppUser user = account();
    String secret = totp.newSecret();
    assertThatThrownBy(() -> totp.enable(user, secret, "abc"))
        .isInstanceOf(RuleViolationException.class);
    assertThat(totp.isEnabled(user)).isFalse();

    assertThat(totp.enable(user, secret, current(secret)))
        .hasSize(10)
        .doesNotHaveDuplicates()
        .allMatch(c -> c.matches("([A-Z2-7]{4}-){3}[A-Z2-7]{4}"));
    assertThat(totp.isEnabled(user)).isTrue();
    // Kod użyty przy włączaniu nie działa już przy logowaniu.
    assertThat(totp.verify(user, current(secret))).isFalse();
    String another = totp.newSecret();
    assertThatThrownBy(() -> totp.enable(user, another, current(another)))
        .hasMessageContaining("już włączona");
  }

  @Test
  void recoveryCodesWorkOnceAndCanBeReplaced() {
    AppUser user = account();
    String secret = totp.newSecret();
    List<String> codes = totp.enable(user, secret, current(secret));
    assertThat(totp.verify(account(), codes.get(0))).isFalse();
    assertThat(totp.verify(user, codes.get(0).toLowerCase())).isTrue();
    assertThat(totp.verify(user, codes.get(0))).isFalse();
    assertThat(totp.remainingRecoveryCodes(user)).isEqualTo(9);

    List<String> renewed = totp.renewRecoveryCodes(user, codes.get(1));
    assertThat(totp.verify(user, codes.get(2))).isFalse();
    assertThat(totp.verify(user, renewed.get(0))).isTrue();
    assertThatThrownBy(() -> totp.renewRecoveryCodes(user, "000"))
        .isInstanceOf(RuleViolationException.class);
  }

  @Test
  void concurrentUseOfOneCodeSucceedsOnce() throws Exception {
    AppUser user = account();
    String code = current(enable(user));
    try (var threads = Executors.newFixedThreadPool(8)) {
      Callable<Boolean> attempt = () -> totp.verify(user, code);
      long accepted =
          threads.invokeAll(IntStream.range(0, 8).mapToObj(i -> attempt).toList()).stream()
              .filter(f -> f.resultNow())
              .count();
      assertThat(accepted).isEqualTo(1);
    }
  }

  @Test
  void disablingNeedsCodeOrAdministrator() {
    AppUser user = account();
    AppUser admin = account();
    String secret = enable(user);
    assertThatThrownBy(() -> totp.disable(user, "zly")).isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> totp.disableFor(user.getId(), user))
        .isInstanceOf(RuleViolationException.class);
    assertThat(totp.isEnabled(user)).isTrue();
    totp.disable(user, current(secret));
    assertThat(totp.isEnabled(user)).isFalse();
    assertThat(totp.remainingRecoveryCodes(user)).isZero();

    enable(user);
    assertThat(totp.enabledAccounts()).contains(user.getId()).doesNotContain(admin.getId());
    totp.disableFor(user.getId(), admin);
    assertThat(totp.isEnabled(user)).isFalse();
  }

  @Test
  void databaseCopyDoesNotRevealSecret() {
    AppUser user = account();
    AppUser other = account();
    String secret = enable(user);
    String stored =
        jdbc.sql("select encrypted_secret from user_totp where user_id = :id")
            .param("id", user.getId())
            .query(String.class)
            .single();
    assertThat(stored).doesNotContain(secret);
    assertThat(secrets.decrypt(user.getId(), stored)).contains(secret);
    // Wiersza przepisanego na inne konto nie da się użyć.
    assertThat(secrets.decrypt(other.getId(), stored)).isEmpty();
    assertThat(secrets.decrypt(user.getId(), "uszkodzony")).isEmpty();

    // Inny klucz i brak klucza: start serwisu to zauważy.
    assertThat(secrets.unreadable()).isZero();
    for (String key : List.of("", Base64.getEncoder().encodeToString(new byte[32]))) {
      TotpSecrets changed = new TotpSecrets(key, jdbc);
      assertThat(changed.decrypt(user.getId(), stored)).isEmpty();
      assertThat(changed.unreadable()).isPositive();
    }
    assertThatThrownBy(() -> new TotpSecrets("za-krotki", jdbc))
        .hasMessageContaining("32 bajty")
        .hasMessageNotContaining("za-krotki");
  }

  @Test
  void serviceOwnerUsesPasskeyInstead() {
    AppUser owner = users.findByServiceOwnerTrue().orElseThrow();
    String secret = totp.newSecret();
    assertThatThrownBy(() -> totp.enable(owner, secret, current(secret)))
        .hasMessageContaining("klucza dostępu");
  }

  @Test
  void uriNamesInstanceAndAccount() {
    AppUser user = account();
    assertThat(totp.provisioningUri(user, "ABCD"))
        .startsWith("otpauth://totp/Incydentariusz%20%28localhost%29:")
        .contains(user.getEmail().replace("@", "%40"), "secret=ABCD", "digits=6", "period=30");
  }

  private AppUser account() {
    return users.save(
        new AppUser(
            TestData.uniqueSlug() + "@example.test", "Czytelnik", Role.READER, Instant.now()));
  }

  private String enable(AppUser user) {
    String secret = totp.newSecret();
    totp.enable(user, secret, current(secret));
    // Jak po chwili od włączenia: bieżące okno znów jest wolne.
    jdbc.sql("update user_totp set last_used_step = 0 where user_id = :id")
        .param("id", user.getId())
        .update();
    return secret;
  }

  private static String current(String secret) {
    return TotpCodes.code(TotpCodes.fromBase32(secret), Instant.now().getEpochSecond() / 30);
  }
}
