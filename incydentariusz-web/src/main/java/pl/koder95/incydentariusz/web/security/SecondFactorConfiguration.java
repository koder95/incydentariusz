package pl.koder95.incydentariusz.web.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.security.authorization.AllRequiredFactorsAuthorizationManager;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManagerFactory;
import org.springframework.security.authorization.DefaultAuthorizationManagerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.webauthn.management.JdbcPublicKeyCredentialUserEntityRepository;
import org.springframework.security.web.webauthn.management.JdbcUserCredentialRepository;
import org.springframework.security.web.webauthn.management.PublicKeyCredentialUserEntityRepository;
import org.springframework.security.web.webauthn.management.UserCredentialRepository;

/** Klucze dostępu w bazie i wymóg drugiego składnika. */
@Configuration(proxyBeanMethods = false)
class SecondFactorConfiguration {

  @Bean
  PublicKeyCredentialUserEntityRepository publicKeyCredentialUserEntityRepository(
      JdbcOperations jdbc) {
    return new JdbcPublicKeyCredentialUserEntityRepository(jdbc);
  }

  @Bean
  UserCredentialRepository userCredentialRepository(JdbcOperations jdbc) {
    return new JdbcUserCredentialRepository(jdbc);
  }

  /**
   * Każda reguła wymagająca logowania sprawdza też drugi składnik: klucz dostępu właściciela
   * serwisu i kod kont z włączoną weryfikacją. Brakujący składnik prowadzi do swojego kroku
   * logowania.
   */
  @Bean
  AuthorizationManagerFactory<Object> secondFactorAuthorization() {
    AllRequiredFactorsAuthorizationManager<Object> passkey =
        AllRequiredFactorsAuthorizationManager.builder()
            .requireFactor(factor -> factor.passwordAuthority())
            .requireFactor(factor -> factor.webauthnAuthority())
            .build();
    AllRequiredFactorsAuthorizationManager<Object> code =
        AllRequiredFactorsAuthorizationManager.builder()
            .requireFactor(factor -> factor.authority(SecondFactor.CODE_AUTHORITY))
            .build();
    DefaultAuthorizationManagerFactory<Object> factory = new DefaultAuthorizationManagerFactory<>();
    factory.setAdditionalAuthorization((authentication, context) -> {
      Authentication auth = authentication.get();
      if (SecondFactor.awaitsCode(auth)) {
        return code.authorize(authentication, context);
      }
      return SecondFactor.isPasskeyRequiredFor(auth)
          ? passkey.authorize(authentication, context)
          : new AuthorizationDecision(true);
    });
    return factory;
  }
}
