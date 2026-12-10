package pl.koder95.incydentariusz.web.security;

import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.authentication.ExceptionMappingAuthenticationFailureHandler;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

/**
 * Bezpieczeństwo warstwy web. Strony do przeglądania rejestru są publiczne; konto jest potrzebne do
 * zgłaszania, edycji i ustawień konta; panel administracyjny wymaga roli ADMIN. Uprawnienia w
 * organizacjach sprawdzają kontrolery przez {@code AccessPolicy}.
 */
@Configuration(proxyBeanMethods = false)
public class WebSecurityConfiguration {

  @Bean
  SecurityFilterChain securityFilterChain(HttpSecurity http, AbuseProtection protection)
      throws Exception {
    http.authorizeHttpRequests(auth ->
            auth.requestMatchers("/css/**", "/js/**", "/img/**", "/favicon.ico", "/error")
                .permitAll()
                .requestMatchers("/actuator/health/**", "/actuator/info")
                .permitAll()
                .requestMatchers("/admin/**")
                .hasRole("ADMIN")
                .requestMatchers(
                    "/account/**", "/incidents/new", "/incidents/*/edit", "/orgs/*/informants/new")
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
                    "/informants/**",
                    "/taxonomy",
                    "/register",
                    "/register/confirm")
                .permitAll()
                .requestMatchers(POST, "/register")
                .permitAll()
                .anyRequest()
                .authenticated())
        .addFilterBefore(
            new LoginThrottleFilter(protection), UsernamePasswordAuthenticationFilter.class)
        .formLogin(form ->
            form.loginPage("/login")
                .successHandler(successHandler(protection))
                .failureHandler(failureHandler(protection))
                .permitAll())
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

  /** Udane logowanie zeruje licznik nieudanych prób konta. */
  private static AuthenticationSuccessHandler successHandler(AbuseProtection protection) {
    SavedRequestAwareAuthenticationSuccessHandler target =
        new SavedRequestAwareAuthenticationSuccessHandler();
    return (request, response, authentication) -> {
      protection.loginSucceeded(request);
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
