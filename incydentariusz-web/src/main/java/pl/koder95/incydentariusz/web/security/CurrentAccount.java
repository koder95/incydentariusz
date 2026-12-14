package pl.koder95.incydentariusz.web.security;

import java.util.Locale;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;

/**
 * Konto zalogowanego użytkownika z bazy; {@code null} dla niezalogowanych i dla właściciela
 * serwisu, który nie potwierdził jeszcze logowania kluczem dostępu (do tego czasu nie ma żadnych
 * uprawnień).
 */
@Component
public class CurrentAccount {

  private final AppUserRepository users;

  CurrentAccount(AppUserRepository users) {
    this.users = users;
  }

  /** Konto bieżącego żądania albo {@code null}. */
  public AppUser get() {
    return of(SecurityContextHolder.getContext().getAuthentication());
  }

  /** Konto dla podanego uwierzytelnienia albo {@code null}. */
  public AppUser of(Authentication auth) {
    if (!SecondFactor.isSignedIn(auth) || !SecondFactor.isComplete(auth)) {
      return null;
    }
    return users.findByEmail(auth.getName().toLowerCase(Locale.ROOT)).orElse(null);
  }
}
