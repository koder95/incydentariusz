package pl.koder95.incydentariusz.common;

import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Wspólna konfiguracja modułu logiki. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({IncydentariuszProperties.class, LegalProperties.class})
class CoreConfiguration {

  /** Zegar systemowy; testy mogą go podmienić, by ustalić rok w identyfikatorach. */
  @Bean
  Clock clock() {
    return Clock.systemDefaultZone();
  }

  /**
   * Zadania cykliczne (wysyłka kolejki e-maili, dzienne podsumowania). Testy wyłączają je
   * ustawieniem {@code incydentariusz.scheduling.enabled=false} i wywołują zadania wprost.
   */
  @Configuration(proxyBeanMethods = false)
  @EnableScheduling
  @ConditionalOnProperty(
      name = "incydentariusz.scheduling.enabled",
      havingValue = "true",
      matchIfMissing = true)
  static class SchedulingConfiguration {}

  /** Skróty haseł kont (bcrypt z prefiksem algorytmu, więc algorytm można później zmienić). */
  @Bean
  PasswordEncoder passwordEncoder() {
    return PasswordEncoderFactories.createDelegatingPasswordEncoder();
  }
}
