package pl.koder95.incydentariusz.web.security;

import java.util.Locale;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;

/** Konto zalogowanego użytkownika z bazy; {@code null} dla niezalogowanych. */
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
    if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
      return null;
    }
    return users.findByEmail(auth.getName().toLowerCase(Locale.ROOT)).orElse(null);
  }
}
