package pl.koder95.incydentariusz.common;

import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Wspólna konfiguracja modułu logiki. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(IncydentariuszProperties.class)
class CoreConfiguration {

  /** Zegar systemowy; testy mogą go podmienić, by ustalić rok w identyfikatorach. */
  @Bean
  Clock clock() {
    return Clock.systemDefaultZone();
  }

  /** Skróty haseł kont (bcrypt z prefiksem algorytmu, więc algorytm można później zmienić). */
  @Bean
  PasswordEncoder passwordEncoder() {
    return PasswordEncoderFactories.createDelegatingPasswordEncoder();
  }
}
