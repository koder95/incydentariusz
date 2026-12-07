package pl.koder95.incydentariusz.common;

import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wspólna konfiguracja modułu logiki. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(IncydentariuszProperties.class)
class CoreConfiguration {

  /** Zegar systemowy; testy mogą go podmienić, by ustalić rok w identyfikatorach. */
  @Bean
  Clock clock() {
    return Clock.systemDefaultZone();
  }
}
