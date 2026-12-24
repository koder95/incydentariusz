package pl.koder95.incydentariusz.web.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.Locale;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.FactorGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.filter.OncePerRequestFilter;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;

/**
 * Kończy sesję, której konto wyłączono (R-ROLE-5) albo w której zalogowano się przed zmianą hasła
 * (R-AUTH-11). Uprawnienia zapisane w sesji przy logowaniu nie mogą działać dalej.
 */
class AccountStateFilter extends OncePerRequestFilter {

  private final AppUserRepository users;
  private final SecurityContextLogoutHandler logout = new SecurityContextLogoutHandler();

  AccountStateFilter(AppUserRepository users) {
    this.users = users;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (SecondFactor.isSignedIn(auth)
        && users
            .findByEmail(auth.getName().toLowerCase(Locale.ROOT))
            .filter(user -> !user.isEnabled() || isOutdated(auth, user))
            .isPresent()) {
      logout.logout(request, response, auth);
    }
    chain.doFilter(request, response);
  }

  /** Czy któryś składnik logowania potwierdzono przed zmianą hasła. */
  private static boolean isOutdated(Authentication auth, AppUser user) {
    Instant changed = user.getCredentialsChangedAt();
    return changed != null
        && auth.getAuthorities().stream()
            .anyMatch(a ->
                a instanceof FactorGrantedAuthority factor
                    && factor.getIssuedAt().isBefore(changed));
  }
}
