package pl.koder95.incydentariusz.web.security;

import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.HEAD;
import static org.springframework.http.HttpMethod.POST;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.security.authorization.AuthenticatedAuthorizationManager;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.annotation.authorization.EnableMultiFactorAuthentication;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.authentication.ExceptionMappingAuthenticationFailureHandler;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.util.unit.DataSize;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.user.AppUserRepository;

/**
 * Bezpieczeństwo warstwy web. Strony do przeglądania rejestru są publiczne; konto jest potrzebne do
 * zgłaszania, edycji i ustawień konta; panel administracyjny wymaga roli ADMIN. Uprawnienia w
 * organizacjach sprawdzają kontrolery przez {@code AccessPolicy}. Właściciel serwisu loguje się
 * hasłem i kluczem dostępu (WebAuthn), patrz {@link SecondFactor}.
 */
@Configuration(proxyBeanMethods = false)
// Same filtry łączące składniki; wymagania określa SecondFactorConfiguration.
@EnableMultiFactorAuthentication(authorities = {})
public class WebSecurityConfiguration {

  @Bean
  SecurityFilterChain securityFilterChain(
      HttpSecurity http,
      AbuseProtection protection,
      Passkeys passkeys,
      AppUserRepository users,
      IncydentariuszProperties properties,
      @Value("${spring.servlet.multipart.max-request-size:12MB}") DataSize uploadLimit)
      throws Exception {
    URI site = URI.create(properties.baseUrl());
    http.authorizeHttpRequests(auth ->
            auth.requestMatchers("/css/**", "/js/**", "/img/**", "/favicon.ico", "/error")
                .permitAll()
                .requestMatchers("/actuator/health/**", "/actuator/info")
                .permitAll()
                // Informatorzy (lista, szczegóły, rejestracja) są tylko dla administracji.
                .requestMatchers("/admin/**", "/informants/**", "/orgs/*/informants/**")
                .hasRole("ADMIN")
                // Zależności projektów są zastrzeżone (R-DEP-3); ta reguła musi stać przed
                // publicznym /projects/**.
                // Tak samo załączniki (R-INC-11) i zadania (R-TASK-4) przed publicznym /orgs/**.
                .requestMatchers(
                    "/projects/*/*/dependencies/**", "/orgs/*/attachments/**", "/orgs/*/tasks/**")
                .authenticated()
                .requestMatchers(
                    "/account/**", "/incidents/new", "/incidents/requests/**", "/incidents/*/edit")
                .authenticated()
                .requestMatchers(
                    GET,
                    "/",
                    "/login",
                    "/incidents/**",
                    "/orgs/**",
                    "/projects/**",
                    "/cve/**",
                    "/cwe/**",
                    "/taxonomy",
                    "/register",
                    "/register/confirm",
                    "/password/forgot",
                    "/password/reset",
                    "/email/confirm",
                    "/account-deleted",
                    "/unsubscribe",
                    // Strony prawne i zgłaszanie treści (R-LAW-2, R-LAW-6) są dla każdej osoby.
                    "/privacy",
                    "/terms",
                    "/contact",
                    "/accessibility",
                    "/report")
                .permitAll()
                // Publiczne API i kanał Atom są tylko do odczytu i nie zależą od konta (R-UI-6).
                .requestMatchers(GET, "/api/v1/**", "/feeds/**")
                .permitAll()
                .requestMatchers(HEAD, "/api/v1/**", "/feeds/**")
                .permitAll()
                .requestMatchers(
                    POST,
                    "/register",
                    "/report",
                    "/unsubscribe",
                    "/password/forgot",
                    "/password/reset")
                .permitAll()
                // Krok klucza dostępu: wystarczy hasło, bo tu dodaje się drugi składnik.
                .requestMatchers(GET, "/login/passkey")
                .access(AuthenticatedAuthorizationManager.authenticated())
                .requestMatchers("/login/code")
                .access(AuthenticatedAuthorizationManager.authenticated())
                // Usuwanie kluczy ma własny formularz, który chroni ostatni z nich.
                .requestMatchers(DELETE, "/webauthn/register/*")
                .denyAll()
                .requestMatchers(POST, "/webauthn/register")
                .access(firstPasskeyOrSecondFactor(passkeys))
                .anyRequest()
                .authenticated())
        // Wypis linkiem z e-maila (RFC 8058): klient poczty wysyła POST bez sesji i tokenu CSRF;
        // uprawnieniem jest losowy token subskrypcji w treści żądania.
        .csrf(csrf ->
            csrf.ignoringRequestMatchers(
                PathPatternRequestMatcher.withDefaults().matcher(POST, "/unsubscribe")))
        .addFilterBefore(new UploadLimitFilter(uploadLimit), CsrfFilter.class)
        .addFilterBefore(
            new LoginThrottleFilter(protection), UsernamePasswordAuthenticationFilter.class)
        .addFilterBefore(new AccountStateFilter(users), AnonymousAuthenticationFilter.class)
        .exceptionHandling(errors ->
            errors.defaultDeniedHandlerForMissingAuthority(
                new LoginUrlAuthenticationEntryPoint("/login/code"), SecondFactor.CODE_AUTHORITY))
        .formLogin(form ->
            form.loginPage("/login")
                .successHandler(successHandler(protection))
                .failureHandler(failureHandler(protection))
                .permitAll())
        .webAuthn(webAuthn ->
            webAuthn
                .rpName("Incydentariusz")
                .rpId(site.getHost())
                .allowedOrigins(origin(site))
                .disableDefaultRegistrationPage(true))
        .logout(logout -> logout.logoutSuccessUrl("/?logout").permitAll())
        .headers(headers ->
            headers
                .contentSecurityPolicy(csp ->
                    csp.policyDirectives(
                        "default-src 'self'; img-src 'self' data:; style-src 'self';"
                            + " script-src 'self'; object-src 'none'; base-uri 'self';"
                            + " form-action 'self'; frame-ancestors 'none'"))
                .referrerPolicy(
                    referrer -> referrer.policy(ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN)));
    return http.build();
  }

  /**
   * Pierwszy klucz dostępu można dodać po samym haśle. Kolejne, gdy klucz już istnieje, dopiero po
   * potwierdzeniu istniejącym kluczem, żeby samo hasło nie wystarczyło do przejęcia konta.
   */
  private static AuthorizationManager<RequestAuthorizationContext> firstPasskeyOrSecondFactor(
      Passkeys passkeys) {
    return (authentication, context) -> {
      Authentication auth = authentication.get();
      boolean allowed =
          SecondFactor.isSignedIn(auth)
              && !SecondFactor.awaitsCode(auth)
              && (SecondFactor.isComplete(auth) || passkeys.count(auth.getName()) == 0);
      return new AuthorizationDecision(allowed);
    };
  }

  /** Źródło (schemat, host, port) adresu serwisu, z którego przeglądarka wysyła klucze. */
  private static String origin(URI site) {
    String port = site.getPort() == -1 ? "" : ":" + site.getPort();
    return site.getScheme() + "://" + site.getHost() + port;
  }

  /**
   * Udane logowanie zeruje licznik nieudanych prób konta. Właściciel serwisu po haśle przechodzi do
   * kroku klucza dostępu, a konto z włączoną weryfikacją do kroku z kodem.
   */
  private static AuthenticationSuccessHandler successHandler(AbuseProtection protection) {
    SavedRequestAwareAuthenticationSuccessHandler target =
        new SavedRequestAwareAuthenticationSuccessHandler();
    return (request, response, authentication) -> {
      protection.loginSucceeded(request);
      if (SecondFactor.awaitsPasskey(authentication)) {
        response.sendRedirect(request.getContextPath() + "/login/passkey");
        return;
      }
      if (SecondFactor.awaitsCode(authentication)) {
        response.sendRedirect(request.getContextPath() + "/login/code");
        return;
      }
      target.onAuthenticationSuccess(request, response, authentication);
    };
  }

  /**
   * Niepotwierdzony adres ma osobny komunikat; pozostałe błędy jeden wspólny. Złe hasło i nieznany
   * adres liczą się do limitu prób.
   */
  private static ExceptionMappingAuthenticationFailureHandler failureHandler(
      AbuseProtection protection) {
    ExceptionMappingAuthenticationFailureHandler handler =
        new ExceptionMappingAuthenticationFailureHandler() {
          @Override
          public void onAuthenticationFailure(
              HttpServletRequest request,
              HttpServletResponse response,
              AuthenticationException exception)
              throws IOException, ServletException {
            if (exception instanceof BadCredentialsException) {
              protection.loginFailed(request);
            }
            super.onAuthenticationFailure(request, response, exception);
          }
        };
    handler.setDefaultFailureUrl("/login?error");
    handler.setExceptionMappings(
        Map.of(CredentialsExpiredException.class.getName(), "/login?unconfirmed"));
    return handler;
  }
}
