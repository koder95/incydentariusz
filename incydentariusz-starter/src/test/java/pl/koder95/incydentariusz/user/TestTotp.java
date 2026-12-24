package pl.koder95.incydentariusz.user;

import java.time.Instant;

/** Aplikacja uwierzytelniająca na potrzeby testów. */
public final class TestTotp {

  private TestTotp() {}

  public static String code(String secret) {
    return TotpCodes.code(
        TotpCodes.fromBase32(secret.replace(" ", "")), Instant.now().getEpochSecond() / 30);
  }
}
