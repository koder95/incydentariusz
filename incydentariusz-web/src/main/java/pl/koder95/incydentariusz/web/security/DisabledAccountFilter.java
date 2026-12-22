package pl.koder95.incydentariusz.web.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Locale;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.filter.OncePerRequestFilter;
import pl.koder95.incydentariusz.user.AppUserRepository;

/**
 * Kończy trwającą sesję wyłączonego konta (R-ROLE-5). Rola zapisana w sesji przy logowaniu nie może
 * działać po wyłączeniu konta, np. w panelu administracyjnym.
 */
class DisabledAccountFilter extends OncePerRequestFilter {

  private final AppUserRepository users;
  private final SecurityContextLogoutHandler logout = new SecurityContextLogoutHandler();

  DisabledAccountFilter(AppUserRepository users) {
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
            .filter(user -> !user.isEnabled())
            .isPresent()) {
      logout.logout(request, response, auth);
    }
    chain.doFilter(request, response);
  }
}
