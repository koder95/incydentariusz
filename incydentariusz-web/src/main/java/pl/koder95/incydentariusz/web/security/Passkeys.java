package pl.koder95.incydentariusz.web.security;

import org.springframework.security.web.webauthn.api.PublicKeyCredentialUserEntity;
import org.springframework.security.web.webauthn.management.PublicKeyCredentialUserEntityRepository;
import org.springframework.security.web.webauthn.management.UserCredentialRepository;
import org.springframework.stereotype.Component;

/** Odczyt zarejestrowanych kluczy dostępu konta. */
@Component
public class Passkeys {

  private final PublicKeyCredentialUserEntityRepository userEntities;
  private final UserCredentialRepository credentials;

  Passkeys(
      PublicKeyCredentialUserEntityRepository userEntities, UserCredentialRepository credentials) {
    this.userEntities = userEntities;
    this.credentials = credentials;
  }

  /** Liczba kluczy zarejestrowanych dla konta o podanym adresie e-mail. */
  public int count(String email) {
    PublicKeyCredentialUserEntity entity = userEntities.findByUsername(email);
    return entity == null ? 0 : credentials.findByUserId(entity.getId()).size();
  }
}
