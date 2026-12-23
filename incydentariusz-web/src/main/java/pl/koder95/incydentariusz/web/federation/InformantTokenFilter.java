package pl.koder95.incydentariusz.web.federation;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import org.springframework.web.filter.OncePerRequestFilter;
import pl.koder95.incydentariusz.federation.Informant;
import pl.koder95.incydentariusz.federation.InformantService;
import pl.koder95.incydentariusz.federation.SignedExchange;

/**
 * Wpuszcza do {@code /api/federation/v1} tylko aktywnych informatorów z ważnym tokenem. Bez tokenu
 * działa jedynie {@code /hello}, którym informator sprawdza, czy rozmawia z oficjalną centralą. U
 * informatora całe API udaje, że go nie ma.
 */
class InformantTokenFilter extends OncePerRequestFilter {

  /** Atrybut żądania z rozpoznanym {@link Informant}. */
  static final String INFORMANT = InformantTokenFilter.class.getName() + ".informant";

  private static final String BEARER = "Bearer ";

  private final InformantService informants;
  private final SignedResponses responses;

  InformantTokenFilter(InformantService informants, SignedResponses responses) {
    this.informants = informants;
    this.responses = responses;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    if (!informants.isAvailable()) {
      response.setStatus(404);
      return;
    }
    if (!SignedExchange.isNonce(request.getHeader(SignedExchange.NONCE))) {
      response.setStatus(400);
      return;
    }
    String path = request.getRequestURI().substring(request.getContextPath().length());
    if (!path.equals(SignedExchange.BASE_PATH + "/hello")) {
      String header = request.getHeader("Authorization");
      Optional<Informant> informant =
          header != null && header.startsWith(BEARER)
              ? informants.authenticate(header.substring(BEARER.length()).strip())
              : Optional.empty();
      if (informant.isEmpty()) {
        responses.problem(request, response, 401, "Nieprawidłowy token informatora.");
        return;
      }
      request.setAttribute(INFORMANT, informant.get());
    }
    chain.doFilter(request, response);
  }
}
