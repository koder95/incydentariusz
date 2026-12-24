package pl.koder95.incydentariusz.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TotpCodesTest {

  private static final byte[] SECRET = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

  /** Wartości z RFC 6238 (dodatek B, SHA-1), skrócone do 6 cyfr. */
  @ParameterizedTest
  @CsvSource({
    "59, 287082",
    "1111111109, 081804",
    "1111111111, 050471",
    "1234567890, 005924",
    "2000000000, 279037",
    "20000000000, 353130"
  })
  void matchesRfcVectors(long time, String code) {
    assertThat(TotpCodes.code(SECRET, time / 30)).isEqualTo(code);
  }

  @Test
  void acceptsOnlyNeighbouringWindows() {
    Instant now = Instant.ofEpochSecond(1_234_567_890);
    long step = now.getEpochSecond() / 30;
    for (long shift = -1; shift <= 1; shift++) {
      assertThat(TotpCodes.matchingStep(SECRET, TotpCodes.code(SECRET, step + shift), now))
          .hasValue(step + shift);
    }
    assertThat(TotpCodes.matchingStep(SECRET, TotpCodes.code(SECRET, step - 2), now)).isEmpty();
    assertThat(TotpCodes.matchingStep(SECRET, TotpCodes.code(SECRET, step + 2), now)).isEmpty();
    assertThat(TotpCodes.matchingStep(SECRET, "", now)).isEmpty();
  }

  @Test
  void base32MatchesRfcAndReverses() {
    assertThat(TotpCodes.toBase32("foobar".getBytes(StandardCharsets.US_ASCII)))
        .isEqualTo("MZXW6YTBOI");
    assertThat(TotpCodes.toBase32(SECRET)).isEqualTo("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ");
    for (int length = 0; length < 25; length++) {
      byte[] bytes = OneTimeTokens.randomBytes(length);
      assertThat(TotpCodes.fromBase32(TotpCodes.toBase32(bytes))).isEqualTo(bytes);
    }
  }
}
