package pl.koder95.incydentariusz.federation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.InstanceMode;

class CentralTrustTest {

  private static final Instant NOW = Instant.parse("2027-01-10T12:00:00Z");
  private static final Duration MONTH = Duration.ofDays(30);
  private static final byte[] DATA = "dane".getBytes(StandardCharsets.UTF_8);

  private final KeyPair root = CentralKeys.generate();
  private final KeyPair working = CentralKeys.generate();
  private final CentralTrust trust = trust(NOW);

  @Test
  void acceptsDataSignedByAuthorizedCentral() {
    CentralSigner signer = central(working, issue(root, working, NOW), NOW);
    CentralAuthorization authorization = trust.check(signer.authorization(), null);
    trust.verify(authorization, DATA, signer.sign(DATA));
    // To samo upoważnienie w kolejnym połączeniu nadal jest ważne.
    assertThat(trust.check(signer.authorization(), authorization)).isEqualTo(authorization);

    assertRejected(() -> trust.verify(authorization, new byte[] {9}, signer.sign(DATA)), "podpis");
    for (String signature : new String[] {null, "", "!!!", "AAAA"}) {
      assertRejected(() -> trust.verify(authorization, DATA, signature), "podpis");
    }
    // Podpis klucza głównego pod upoważnieniem nie jest podpisem danych.
    String[] parts = signer.authorization().split("\\.");
    CentralAuthorization self = trust.check(issue(root, root, NOW), null);
    assertRejected(
        () -> trust.verify(self, Base64.getUrlDecoder().decode(parts[0]), parts[1]), "podpis");
  }

  @Test
  void rejectsForeignAndDamagedAuthorization() {
    KeyPair foreign = CentralKeys.generate();
    assertRejected(() -> trust.check(issue(foreign, working, NOW), null), "klucz główny");
    String valid = issue(root, working, NOW);
    String other = issue(root, foreign, NOW);
    String mixed = other.split("\\.")[0] + "." + valid.split("\\.")[1];
    assertRejected(() -> trust.check(mixed, null), "klucz główny");
    for (String broken : new String[] {null, " ", "x", "..", valid + ".AA", "@@.@@"}) {
      assertThatThrownBy(() -> trust.check(broken, null))
          .as(broken)
          .isInstanceOf(UntrustedCentralException.class);
    }
    assertRejected(
        () -> new CentralTrust(new CentralRootKey(null), clock(NOW)).check(valid, null),
        "wbudowanego");
  }

  @Test
  void rejectsExpiredRevokedAndFutureAuthorization() {
    String old = issue(root, working, NOW);
    assertRejected(() -> trust(NOW.plus(MONTH)).check(old, null), "wygasło");
    assertRejected(
        () -> trust.check(issue(root, working, NOW.plus(Duration.ofHours(2))), null),
        "przyszłości");

    KeyPair next = CentralKeys.generate();
    CentralTrust later = trust(NOW.plusSeconds(60));
    CentralAuthorization known = later.check(issue(root, next, NOW.plusSeconds(1)), null);
    assertRejected(() -> later.check(old, known), "unieważnione");
    // Nowsze zastępuje znane.
    CentralAuthorization first = later.check(old, null);
    assertThat(later.check(known.encoded(), first)).isEqualTo(known);
  }

  @Test
  void centralDoesNotStartWithoutValidKey() {
    String valid = issue(root, working, NOW);
    assertNotStarted(null, null);
    assertNotStarted(null, valid);
    assertNotStarted("bzdura", valid);
    assertNotStarted(CentralKeys.encode(CentralKeys.generate().getPrivate()), valid);
    assertNotStarted(CentralKeys.encode(working.getPrivate()), issue(working, working, NOW));
    assertNotStarted(
        CentralKeys.encode(working.getPrivate()), issue(root, working, NOW.minus(MONTH)));
  }

  @Test
  void keyThatExpiresWhileRunningStopsSigning() {
    Instant[] now = {NOW};
    Clock moving =
        new Clock() {
          @Override
          public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
          }

          @Override
          public Clock withZone(java.time.ZoneId zone) {
            return this;
          }

          @Override
          public Instant instant() {
            return now[0];
          }
        };
    CentralSigner signer =
        new CentralSigner(
            properties(InstanceMode.CENTRAL),
            new CentralKeyProperties(
                CentralKeys.encode(working.getPrivate()), issue(root, working, NOW)),
            new CentralTrust(new CentralRootKey(root.getPublic()), moving),
            moving);
    assertThat(signer.sign(DATA)).isNotBlank();
    now[0] = NOW.plus(MONTH);
    assertThatThrownBy(() -> signer.sign(DATA)).hasMessageContaining("wygasł");
  }

  @Test
  void informantStartsWithoutKeysButCannotSign() {
    CentralSigner informant =
        new CentralSigner(
            properties(InstanceMode.INFORMANT),
            new CentralKeyProperties(null, null),
            trust,
            clock(NOW));
    assertThatThrownBy(() -> informant.sign(DATA)).hasMessageContaining("tylko centrala");
    assertThat(new CentralKeyProperties("sekret", "a").toString()).doesNotContain("sekret");
  }

  private void assertNotStarted(String key, String authorization) {
    assertThatThrownBy(() ->
            new CentralSigner(
                properties(InstanceMode.CENTRAL),
                new CentralKeyProperties(key, authorization),
                trust,
                clock(NOW)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Tryb CENTRAL wymaga")
        .hasNoCause();
  }

  private static void assertRejected(
      org.assertj.core.api.ThrowableAssert.ThrowingCallable call, String message) {
    assertThatThrownBy(call)
        .isInstanceOf(UntrustedCentralException.class)
        .hasMessageContaining(message);
  }

  private CentralSigner central(KeyPair key, String authorization, Instant now) {
    return new CentralSigner(
        properties(InstanceMode.CENTRAL),
        new CentralKeyProperties(CentralKeys.encode(key.getPrivate()), authorization),
        trust(now),
        clock(now));
  }

  private CentralTrust trust(Instant now) {
    return new CentralTrust(new CentralRootKey(root.getPublic()), clock(now));
  }

  private static String issue(KeyPair signer, KeyPair key, Instant at) {
    return CentralAuthorization.issue(signer.getPrivate(), key.getPublic(), at, at.plus(MONTH));
  }

  private static Clock clock(Instant now) {
    return Clock.fixed(now, ZoneOffset.UTC);
  }

  private static IncydentariuszProperties properties(InstanceMode mode) {
    return new IncydentariuszProperties(null, null, List.of(), null, false, null, null, mode);
  }
}
