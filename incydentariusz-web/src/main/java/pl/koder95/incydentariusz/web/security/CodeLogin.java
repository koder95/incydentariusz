package pl.koder95.incydentariusz.web.security;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.FactorGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.stereotype.Component;

/** Kończy logowanie po przyjęciu kodu z aplikacji uwierzytelniającej. */
@Component
public class CodeLogin {

  private final HttpSessionSecurityContextRepository contexts =
      new HttpSessionSecurityContextRepository();
  private final SavedRequestAwareAuthenticationSuccessHandler target =
      new SavedRequestAwareAuthenticationSuccessHandler();
  private final SecurityContextLogoutHandler logout = new SecurityContextLogoutHandler();

  /**
   * Dopisuje drugi składnik do sesji i prowadzi na stronę, od której zaczęło się logowanie. Nowy
   * identyfikator sesji, bo dopiero teraz daje ona uprawnienia.
   */
  public void complete(
      HttpServletRequest request, HttpServletResponse response, Authentication auth)
      throws ServletException, IOException {
    Authentication complete =
        auth.toBuilder()
            .authorities(granted ->
                granted.add(
                    FactorGrantedAuthority.withAuthority(SecondFactor.CODE_AUTHORITY).build()))
            .build();
    if (request.getSession(false) != null) {
      request.changeSessionId();
    }
    SecurityContext context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(complete);
    SecurityContextHolder.setContext(context);
    contexts.saveContext(context, request, response);
    target.onAuthenticationSuccess(request, response, complete);
  }

  /** Przerywa logowanie i kończy sesję. */
  public void cancel(
      HttpServletRequest request, HttpServletResponse response, Authentication auth) {
    logout.logout(request, response, auth);
  }
}
