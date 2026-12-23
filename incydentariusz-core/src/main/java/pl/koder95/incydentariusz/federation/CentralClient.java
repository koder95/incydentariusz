package pl.koder95.incydentariusz.federation;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.SecureRandom;
import java.time.Duration;
import org.springframework.stereotype.Component;

/**
 * Połączenia informatora z centralą. Każda odpowiedź musi mieć ważny podpis oficjalnej centrali
 * (R-FED-5), inaczej jej treść nie jest czytana.
 */
@Component
class CentralClient {

  private static final SecureRandom RANDOM = new SecureRandom();

  private final SyncProperties properties;
  private final CentralTrust trust;
  private final CentralLink link;
  private final HttpClient http =
      HttpClient.newBuilder()
          .connectTimeout(Duration.ofSeconds(10))
          // Przekierowanie wysłałoby token pod inny adres.
          .followRedirects(HttpClient.Redirect.NEVER)
          .build();

  CentralClient(SyncProperties properties, CentralTrust trust, CentralLink link) {
    this.properties = properties;
    this.trust = trust;
    this.link = link;
  }

  /** Sprawdzona odpowiedź centrali. */
  record Reply(int status, byte[] body) {}

  /**
   * Sprawdza, czy pod adresem odpowiada oficjalna centrala. Żądanie nie zawiera tokenu ani danych,
   * więc fałszywa centrala niczego się nie dowie.
   */
  void verifyCentral() {
    Reply reply = send("GET", "/hello", null, false);
    if (reply.status() != 200) {
      throw new CentralUnavailableException("Centrala odpowiedziała HTTP " + reply.status() + ".");
    }
  }

  /**
   * Wysyła żądanie z tokenem.
   *
   * @throws CentralUnavailableException gdy centrala nie odpowiada albo odrzuca token
   * @throws UntrustedCentralException gdy odpowiedzi nie podpisała oficjalna centrala
   */
  Reply send(String method, String path, byte[] body) {
    Reply reply = send(method, path, body, true);
    if (reply.status() == 401) {
      throw new CentralUnavailableException(
          "Centrala odrzuciła token. Sprawdź, czy jest aktualny, a informator aktywny.");
    }
    return reply;
  }

  private Reply send(String method, String path, byte[] body, boolean authenticated) {
    URI uri = URI.create(properties.centralUrl() + SignedExchange.BASE_PATH + path);
    byte[] random = new byte[24];
    RANDOM.nextBytes(random);
    String nonce = CentralKeys.encode(random);
    HttpRequest.Builder request =
        HttpRequest.newBuilder(uri)
            .timeout(Duration.ofSeconds(20))
            .header("Accept", "application/json")
            .header(SignedExchange.NONCE, nonce)
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofByteArray(body));
    if (body != null) {
      request.header("Content-Type", "application/json");
    }
    if (authenticated) {
      request.header("Authorization", "Bearer " + properties.token());
    }
    HttpResponse<InputStream> response;
    byte[] content;
    try {
      response = http.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
      try (InputStream in = response.body()) {
        content = in.readNBytes(SignedExchange.MAX_BODY + 1);
      }
    } catch (IOException e) {
      throw new CentralUnavailableException("Centrala nie odpowiada.");
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new CentralUnavailableException("Przerwano połączenie z centralą.");
    }
    if (content.length > SignedExchange.MAX_BODY) {
      throw new CentralUnavailableException("Odpowiedź centrali jest za duża.");
    }
    String signature = response.headers().firstValue(SignedExchange.SIGNATURE).orElse(null);
    if (signature == null) {
      throw new UntrustedCentralException(
          "Odpowiedź HTTP " + response.statusCode() + " bez podpisu oficjalnej centrali.");
    }
    CentralAuthorization known = link.authorization();
    CentralAuthorization authorization =
        trust.check(
            response.headers().firstValue(SignedExchange.AUTHORIZATION).orElse(null), known);
    trust.verify(
        authorization,
        SignedExchange.data(
            method, SignedExchange.BASE_PATH + path, nonce, response.statusCode(), content),
        signature);
    if (known == null || !known.encoded().equals(authorization.encoded())) {
      link.remember(authorization);
    }
    return new Reply(response.statusCode(), content);
  }
}
