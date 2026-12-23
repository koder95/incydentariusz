package pl.koder95.incydentariusz.web.federation;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import pl.koder95.incydentariusz.federation.InformantService;

/**
 * Osobny, bezstanowy łańcuch dla wymiany danych z informatorami: bez sesji, ciasteczek i kont.
 * Tożsamość ustala wyłącznie {@link InformantTokenFilter}.
 */
@Configuration(proxyBeanMethods = false)
class FederationSecurityConfiguration {

  @Bean
  @Order(1)
  SecurityFilterChain federationSecurityFilterChain(
      HttpSecurity http, InformantService informants, SignedResponses responses) throws Exception {
    return http.securityMatcher("/api/federation/**")
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        // Bez ciasteczek nie ma czego podrobić; token jest w nagłówku.
        .csrf(csrf -> csrf.disable())
        .requestCache(cache -> cache.disable())
        .logout(logout -> logout.disable())
        .addFilterBefore(new InformantTokenFilter(informants, responses), AuthorizationFilter.class)
        .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
        .build();
  }
}
