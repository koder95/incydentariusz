package pl.koder95.incydentariusz.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;

class BuiltInAccountsInitializerTest {

  private static final String INFORMANT = "informator@example.test";
  private static final String PASSWORD = "haslo-testowe-1";

  private final AppUserRepository users = mock(AppUserRepository.class);
  private final PasswordEncoder encoder =
      PasswordEncoderFactories.createDelegatingPasswordEncoder();
  private final AppUser owner =
      new AppUser(AppUser.SERVICE_OWNER_EMAIL, "Właściciel", Role.ADMIN, Instant.EPOCH);
  private final AppUser informant = new AppUser(INFORMANT, "Informator", Role.ADMIN, Instant.EPOCH);

  @BeforeEach
  void setUp() {
    when(users.findByServiceOwnerTrue()).thenReturn(Optional.of(owner));
    when(users.findByEmail(INFORMANT)).thenReturn(Optional.of(informant));
    when(users.save(any())).then(returnsFirstArg());
  }

  @Test
  void informantInstanceSetsOnlyInformantPassword() {
    start(INFORMANT, PASSWORD);
    assertThat(encoder.matches(PASSWORD, informant.getPasswordHash())).isTrue();
    assertThat(owner.getPasswordHash()).isNull();
  }

  @Test
  void builtInAccountsHaveConfirmedAddresses() {
    assertThat(owner.isEmailVerified()).isFalse();
    start(INFORMANT, PASSWORD);
    assertThat(owner.isEmailVerified()).isTrue();
    assertThat(informant.isEmailVerified()).isTrue();
  }

  @Test
  void centralSetsServiceOwnerPassword() {
    start(" ", PASSWORD);
    assertThat(encoder.matches(PASSWORD, owner.getPasswordHash())).isTrue();
  }

  @Test
  void restartKeepsHashAndChangedPasswordReplacesIt() {
    start(INFORMANT, PASSWORD);
    String hash = informant.getPasswordHash();
    start(INFORMANT, PASSWORD);
    start(INFORMANT, "");
    assertThat(informant.getPasswordHash()).isEqualTo(hash);

    start(INFORMANT, "inne-haslo-testowe");
    assertThat(encoder.matches("inne-haslo-testowe", informant.getPasswordHash())).isTrue();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "za-krotkie",
        "ąąąąąąąąąąąąąąąąąąąąąąąąąąąąąąąąąąąąą" // 37 znaków, 74 bajty
      })
  void unsuitablePasswordStopsStartWithoutRevealingIt(String password) {
    assertThatThrownBy(() -> start(INFORMANT, password))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("INCYDENTARIUSZ_ADMIN_PASSWORD")
        .hasMessageNotContaining(password);
  }

  private void start(String informantEmail, String password) {
    var properties =
        new IncydentariuszProperties(
            informantEmail, password, List.of(), null, false, null, null, null);
    new BuiltInAccountsInitializer(users, properties, encoder, Clock.systemUTC()).run(null);
  }
}
