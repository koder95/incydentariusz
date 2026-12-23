package pl.koder95.incydentariusz.federation;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Klucze centrali. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({CentralKeyProperties.class, SyncProperties.class})
class FederationConfiguration {

  @Bean
  CentralRootKey centralRootKey() {
    return CentralRootKey.embedded();
  }
}
