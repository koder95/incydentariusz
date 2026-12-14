package pl.koder95.incydentariusz.web.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.web.filter.OncePerRequestFilter;

/** Odrzuca próbę logowania, gdy konto lub adres IP wyczerpały limit nieudanych prób. */
class LoginThrottleFilter extends OncePerRequestFilter {

  private final AbuseProtection protection;

  LoginThrottleFilter(AbuseProtection protection) {
    this.protection = protection;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return !("POST".equals(request.getMethod())
        && (request.getContextPath() + "/login").equals(request.getRequestURI()));
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    if (protection.isLoginBlocked(request)) {
      response.sendRedirect(request.getContextPath() + "/login?blocked");
      return;
    }
    chain.doFilter(request, response);
  }
}
