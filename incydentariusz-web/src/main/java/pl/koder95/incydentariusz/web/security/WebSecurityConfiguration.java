package pl.koder95.incydentariusz.web.security;

import static org.springframework.http.HttpMethod.GET;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

/**
 * Bezpieczeństwo warstwy web. Strony do przeglądania rejestru są publiczne; konto jest potrzebne do
 * zgłaszania, edycji i ustawień konta; panel administracyjny wymaga roli ADMIN. Pełny model ról
 * (READER/REPORTER/ANALYST/ADMIN) dochodzi w kamieniu milowym „Auth i role”.
 */
@Configuration(proxyBeanMethods = false)
public class WebSecurityConfiguration {

  @Bean
  SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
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
                    "/incidents/**",
                    "/orgs/**",
                    "/projects/**",
                    "/cve/**",
                    "/cwe/**",
                    "/informants/**",
                    "/taxonomy",
                    "/register")
                .permitAll()
                .anyRequest()
                .authenticated())
        .formLogin(form -> form.loginPage("/login").permitAll())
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
}
