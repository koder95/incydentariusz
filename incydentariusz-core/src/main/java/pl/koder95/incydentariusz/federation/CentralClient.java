package pl.koder95.incydentariusz.federation;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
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

  /** Tyle zapytań naraz; reszta od razu dostaje odmowę, żeby nie zająć wszystkich wątków. */
  private static final int MAX_QUERIES = 10;

  private static final Duration SYNC_TIMEOUT = Duration.ofSeconds(20);

  /** Tak długo zapytania z przeglądarki ufają ostatniemu sprawdzeniu centrali. */
  private static final Duration VERIFIED_FOR = Duration.ofMinutes(5);

  private final Semaphore queries = new Semaphore(MAX_QUERIES);
  private volatile Long verifiedAt;

  /** Limit czasu zapytań, na które ktoś czeka w przeglądarce; testy go skracają. */
  Duration queryTimeout = Duration.ofSeconds(5);

  /**
   * Sprawdzona odpowiedź centrali.
   *
   * @param requests czy centrala ma żądania utworzenia incydentu
   */
  record Reply(int status, byte[] body, boolean requests) {}

  /**
   * Sprawdza, czy pod adresem odpowiada oficjalna centrala. Żądanie nie zawiera tokenu ani danych,
   * więc fałszywa centrala niczego się nie dowie.
   */
  void verifyCentral() {
    verifyCentral(SYNC_TIMEOUT);
  }

  private void verifyCentral(Duration timeout) {
    verifiedAt = null;
    Reply reply = send("GET", "/hello", null, false, timeout);
    if (reply.status() != 200) {
      throw new CentralUnavailableException("Centrala odpowiedziała HTTP " + reply.status() + ".");
    }
    verifiedAt = System.nanoTime();
  }

  /**
   * Pyta centralę w czasie wyświetlania strony: krótko i bez czekania w kolejce. Token wychodzi
   * dopiero po niedawnym sprawdzeniu centrali.
   *
   * @throws CentralUnavailableException także wtedy, gdy odpowiedź nie pochodzi od oficjalnej
   *     centrali
   */
  Reply query(String path) {
    if (!queries.tryAcquire()) {
      throw new CentralUnavailableException("Za dużo zapytań do centrali naraz.");
    }
    try {
      Long verified = verifiedAt;
      if (verified == null || System.nanoTime() - verified > VERIFIED_FOR.toNanos()) {
        verifyCentral(queryTimeout);
      }
      return authenticated("GET", path, null, queryTimeout);
    } catch (UntrustedCentralException e) {
      verifiedAt = null;
      throw new CentralUnavailableException(e.getMessage());
    } finally {
      queries.release();
    }
  }

  /**
   * Wysyła żądanie z tokenem.
   *
   * @throws CentralUnavailableException gdy centrala nie odpowiada albo odrzuca token
   * @throws UntrustedCentralException gdy odpowiedzi nie podpisała oficjalna centrala
   */
  Reply send(String method, String path, byte[] body) {
    return authenticated(method, path, body, SYNC_TIMEOUT);
  }

  private Reply authenticated(String method, String path, byte[] body, Duration timeout) {
    Reply reply = send(method, path, body, true, timeout);
    if (reply.status() == 401) {
      throw new CentralUnavailableException(
          "Centrala odrzuciła token. Sprawdź, czy jest aktualny, a informator aktywny.");
    }
    return reply;
  }

  private Reply send(
      String method, String path, byte[] body, boolean authenticated, Duration timeout) {
    URI uri = URI.create(properties.centralUrl() + SignedExchange.BASE_PATH + path);
    byte[] random = new byte[24];
    RANDOM.nextBytes(random);
    String nonce = CentralKeys.encode(random);
    HttpRequest.Builder request =
        HttpRequest.newBuilder(uri)
            .timeout(timeout)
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
        // Limit żądania obejmuje tylko nagłówki, a treść może przychodzić bez końca.
        CompletableFuture<Void> limit =
            CompletableFuture.runAsync(
                () -> close(in),
                CompletableFuture.delayedExecutor(timeout.toMillis(), TimeUnit.MILLISECONDS));
        try {
          content = in.readNBytes(SignedExchange.MAX_BODY + 1);
        } finally {
          limit.cancel(false);
        }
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
    boolean requests =
        response
            .headers()
            .firstValue(SignedExchange.PENDING_REQUESTS)
            .filter(count -> !count.equals("0"))
            .isPresent();
    return new Reply(response.statusCode(), content, requests);
  }

  private static void close(InputStream in) {
    try {
      in.close();
    } catch (IOException e) {
      // Czytający dostanie własny błąd.
    }
  }
}
