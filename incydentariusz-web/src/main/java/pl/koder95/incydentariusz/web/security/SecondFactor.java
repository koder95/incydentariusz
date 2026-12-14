package pl.koder95.incydentariusz.web.security;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.FactorGrantedAuthority;
import pl.koder95.incydentariusz.user.AppUser;

/**
 * Drugi składnik logowania. Obowiązuje tylko właściciela serwisu: jego konto musi mieć w jednej
 * sesji potwierdzone hasło i klucz dostępu (WebAuthn).
 */
public final class SecondFactor {

  private SecondFactor() {}

  /** Czy to uwierzytelnienie konta, które wymaga drugiego składnika. */
  public static boolean isRequiredFor(Authentication auth) {
    return isSignedIn(auth) && AppUser.SERVICE_OWNER_EMAIL.equalsIgnoreCase(auth.getName());
  }

  /** Czy uwierzytelnienie ma wszystkie wymagane składniki (konta bez wymogu zawsze tak). */
  public static boolean isComplete(Authentication auth) {
    return !isRequiredFor(auth)
        || has(auth, FactorGrantedAuthority.PASSWORD_AUTHORITY)
            && has(auth, FactorGrantedAuthority.WEBAUTHN_AUTHORITY);
  }

  /** Hasło już potwierdzone, brakuje klucza dostępu. */
  public static boolean awaitsPasskey(Authentication auth) {
    return isRequiredFor(auth)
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
