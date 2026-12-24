package pl.koder95.incydentariusz.web.security;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.FactorGrantedAuthority;
import pl.koder95.incydentariusz.user.AppUser;

/**
 * Drugi składnik logowania. Konto właściciela serwisu musi mieć w jednej sesji potwierdzone hasło i
 * klucz dostępu (WebAuthn), a konto, które włączyło weryfikację, hasło i kod z aplikacji.
 */
public final class SecondFactor {

  /** Składnik potwierdzony kodem z aplikacji albo kodem zapasowym. */
  public static final String CODE_AUTHORITY = "FACTOR_TOTP";

  /** Oznaczenie konta, które przy logowaniu miało włączoną weryfikację kodem. */
  static final String CODE_REQUIRED = "TOTP_REQUIRED";

  private SecondFactor() {}

  /** Czy to uwierzytelnienie konta, które wymaga klucza dostępu. */
  static boolean isPasskeyRequiredFor(Authentication auth) {
    return isSignedIn(auth) && AppUser.SERVICE_OWNER_EMAIL.equalsIgnoreCase(auth.getName());
  }

  /** Czy uwierzytelnienie ma wszystkie wymagane składniki (konta bez wymogu zawsze tak). */
  public static boolean isComplete(Authentication auth) {
    return !awaitsCode(auth)
        && (!isPasskeyRequiredFor(auth)
            || has(auth, FactorGrantedAuthority.PASSWORD_AUTHORITY)
                && has(auth, FactorGrantedAuthority.WEBAUTHN_AUTHORITY));
  }

  /** Pierwszy składnik już potwierdzony, brakuje kodu z aplikacji. */
  public static boolean awaitsCode(Authentication auth) {
    return isSignedIn(auth) && has(auth, CODE_REQUIRED) && !has(auth, CODE_AUTHORITY);
  }

  /** Hasło już potwierdzone, brakuje klucza dostępu. */
  public static boolean awaitsPasskey(Authentication auth) {
    return isPasskeyRequiredFor(auth)
        && has(auth, FactorGrantedAuthority.PASSWORD_AUTHORITY)
        && !has(auth, FactorGrantedAuthority.WEBAUTHN_AUTHORITY);
  }

  static boolean isSignedIn(Authentication auth) {
    return auth != null
        && auth.isAuthenticated()
        && !(auth instanceof AnonymousAuthenticationToken);
  }

  private static boolean has(Authentication auth, String authority) {
    for (GrantedAuthority granted : auth.getAuthorities()) {
      if (authority.equals(granted.getAuthority())) {
        return true;
      }
    }
    return false;
  }
}
