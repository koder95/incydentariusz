package pl.koder95.incydentariusz.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.testcontainers.junit.jupiter.Testcontainers;
import pl.koder95.incydentariusz.PostgresTestcontainersConfiguration;
import pl.koder95.incydentariusz.TestData;
import pl.koder95.incydentariusz.common.LegalProperties;
import pl.koder95.incydentariusz.common.RuleViolationException;

@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
@RecordApplicationEvents
class RegistrationServiceIT {

  private static final String PASSWORD = "haslo-czytelnika";

  @Autowired RegistrationService registration;
  @Autowired AppUserRepository users;
  @Autowired PasswordEncoder encoder;
  @Autowired ApplicationEvents events;

  @Test
  void accountIsActivatedByLinkOnlyOnce() {
    String email = TestData.uniqueSlug() + "@example.test";
    registration.register(" " + email.toUpperCase() + " ", "Czytelnik", PASSWORD, true);

    AppUser user = users.findByEmail(email).orElseThrow();
    assertThat(user.getRole()).isEqualTo(Role.READER);
    assertThat(user.isEmailVerified()).isFalse();
    assertThat(encoder.matches(PASSWORD, user.getPasswordHash())).isTrue();

    String token = token(email);
    assertThat(registration.confirm(token)).isPresent();
    assertThat(users.findByEmail(email).orElseThrow().isEmailVerified()).isTrue();
    assertThat(registration.confirm(token)).isEmpty();
  }

  @Test
  void repeatedRegistrationNeverReplacesPassword() {
    String email = TestData.uniqueSlug() + "@example.test";
    registration.register(email, "Właściciel adresu", PASSWORD, true);
    registration.register(email, "Intruz", "haslo-intruza-123", true);

    AppUser user = users.findByEmail(email).orElseThrow();
    assertThat(user.getDisplayName()).isEqualTo("Właściciel adresu");
    assertThat(encoder.matches(PASSWORD, user.getPasswordHash())).isTrue();
    // Drugi link w ciągu 5 minut nie jest wysyłany (ochrona skrzynki przed zalewem).
    assertThat(links(email)).hasSize(1);
  }

  @Test
  void termsMustBeAccepted() {
    String email = TestData.uniqueSlug() + "@example.test";
    assertThatThrownBy(() -> registration.register(email, "Czytelnik", PASSWORD, false))
        .isInstanceOf(RuleViolationException.class)
        .hasMessageContaining("regulamin");
    assertThat(users.findByEmail(email)).isEmpty();

    registration.register(email, "Czytelnik", PASSWORD, true);
    AppUser user = users.findByEmail(email).orElseThrow();
    assertThat(user.getTermsVersion()).isEqualTo(LegalProperties.BUILT_IN_TERMS);
    assertThat(user.getTermsAcceptedAt()).isNotNull();
  }

  @Test
  void invalidDataIsRejected() {
    assertThatThrownBy(() -> registration.register("bez-malpy", "Nazwa", PASSWORD, true))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> registration.register("a@example.test", "X", PASSWORD, true))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> registration.register("a@example.test", "Nazwa", "krotkie", true))
        .isInstanceOf(RuleViolationException.class);
    assertThat(registration.confirm("nieznany-token")).isEmpty();
  }

  private List<String> links(String email) {
    return events.stream(VerificationMailRequested.class)
        .filter(e -> e.email().equals(email))
        .map(VerificationMailRequested::link)
        .toList();
  }

  private String token(String email) {
    String link = links(email).getLast();
    return link.substring(link.indexOf("token=") + "token=".length());
  }
}
