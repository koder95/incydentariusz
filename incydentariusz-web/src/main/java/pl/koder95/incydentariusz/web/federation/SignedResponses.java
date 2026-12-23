package pl.koder95.incydentariusz.web.federation;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import org.springframework.stereotype.Component;
import pl.koder95.incydentariusz.federation.CentralSigner;
import pl.koder95.incydentariusz.federation.SignedExchange;
import tools.jackson.databind.json.JsonMapper;

/** Odpowiedzi centrali dla informatorów, podpisane kluczem roboczym (R-FED-5), także odmowne. */
@Component
class SignedResponses {

  private final CentralSigner signer;
  private final JsonMapper json = JsonMapper.builder().build();

  SignedResponses(CentralSigner signer) {
    this.signer = signer;
  }

  void write(HttpServletRequest request, HttpServletResponse response, int status, Object content)
      throws IOException {
    byte[] body = json.writeValueAsBytes(content);
    response.setStatus(status);
    response.setContentType("application/json");
    response.setHeader("Cache-Control", "no-store");
    response.setHeader(SignedExchange.AUTHORIZATION, signer.authorization());
    response.setHeader(
        SignedExchange.SIGNATURE,
        signer.sign(
            SignedExchange.data(
                request.getMethod(),
                path(request),
                request.getHeader(SignedExchange.NONCE),
                status,
                body)));
    response.setContentLength(body.length);
    response.getOutputStream().write(body);
  }

  /** Ścieżka z parametrami w postaci z żądania; podpis obejmuje także pytanie. */
  private static String path(HttpServletRequest request) {
    String path = request.getRequestURI().substring(request.getContextPath().length());
    return request.getQueryString() == null ? path : path + "?" + request.getQueryString();
  }

  void problem(HttpServletRequest request, HttpServletResponse response, int status, String detail)
      throws IOException {
    write(request, response, status, Map.of("status", status, "detail", detail));
  }
}
