package pl.koder95.incydentariusz.federation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Base64;
import org.junit.jupiter.api.Test;

class CentralRootKeyTest {

  /** Zmiana klucza odcina wszystkich informatorów od centrali, więc nie może być przypadkowa. */
  @Test
  void embedsOwnersKey() {
    assertThat(CentralRootKey.embedded().key().getAlgorithm()).isEqualTo("EdDSA");
    assertThat(
            Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(CentralRootKey.embedded().key().getEncoded()))
        .isEqualTo("MCowBQYDK2VwAyEAEknNHj8EWz-HUwXgzG23Sh-nCN5Mh9KWlmF_DmQ3oro");
  }
}
