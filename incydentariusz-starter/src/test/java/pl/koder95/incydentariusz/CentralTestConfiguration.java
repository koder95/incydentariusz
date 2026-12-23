package pl.koder95.incydentariusz;

import java.security.KeyPair;
import java.time.Instant;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistrar;
import pl.koder95.incydentariusz.federation.CentralAuthorization;
import pl.koder95.incydentariusz.federation.CentralKeys;
import pl.koder95.incydentariusz.federation.CentralRootKey;

/** Centrala z kluczami na czas testów. Klucz główny podmienia kod testu, nie konfiguracja. */
@TestConfiguration(proxyBeanMethods = false)
public class CentralTestConfiguration {

  private static final KeyPair ROOT = CentralKeys.generate();
  private static final KeyPair WORKING = CentralKeys.generate();

  /** Klucz główny dla drugiej instancji, która ma ufać tej centrali. */
  static CentralRootKey rootKey() {
    return new CentralRootKey(ROOT.getPublic());
  }

  @Bean
  @Primary
  CentralRootKey testRootKey() {
    return rootKey();
  }

  @Bean
  DynamicPropertyRegistrar centralKeys() {
    Instant now = Instant.now();
    return registry -> {
      registry.add("incydentariusz.mode", () -> "CENTRAL");
      registry.add("incydentariusz.central.key", () -> CentralKeys.encode(WORKING.getPrivate()));
      registry.add(
          "incydentariusz.central.authorization",
          () ->
              CentralAuthorization.issue(
                  ROOT.getPrivate(), WORKING.getPublic(), now, now.plusSeconds(3600)));
    };
  }
}
