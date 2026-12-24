package pl.koder95.incydentariusz.federation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Informator rozmawia tylko z oficjalną centralą i tylko na bieżące pytanie. */
class CentralClientTest {

  static final KeyPair ROOT = CentralKeys.generate();
  static final KeyPair WORKING = CentralKeys.generate();

  final List<String> tokens = new CopyOnWriteArrayList<>();
  HttpServer server;
  CentralClient client;
  KeyPair issuer = ROOT;
  boolean signed = true;
  String fixedNonce;
  String signedPath;
  boolean stalled;
  int status = 200;
  final AtomicInteger checks = new AtomicInteger();

  @BeforeEach
  void start() throws Exception {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext(
        "/",
        exchange -> {
          String token = exchange.getRequestHeaders().getFirst("Authorization");
          if (token != null) {
            tokens.add(token);
          }
          byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
          if (signed) {
            Instant now = Instant.now();
            String nonce =
                fixedNonce != null
                    ? fixedNonce
                    : exchange.getRequestHeaders().getFirst(SignedExchange.NONCE);
            exchange
                .getResponseHeaders()
                .set(
                    SignedExchange.AUTHORIZATION,
                    CentralAuthorization.issue(
                        issuer.getPrivate(), WORKING.getPublic(), now, now.plusSeconds(600)));
            exchange
                .getResponseHeaders()
                .set(
                    SignedExchange.SIGNATURE,
                    CentralKeys.encode(
                        CentralKeys.sign(
                            WORKING.getPrivate(),
                            CentralTrust.MESSAGE,
                            SignedExchange.data(
                                exchange.getRequestMethod(),
                                signedPath != null
                                    ? signedPath
                                    : exchange.getRequestURI().toString(),
                                nonce,
                                status,
                                body))));
          }
          if (exchange.getRequestURI().getPath().endsWith("/hello")) {
            checks.incrementAndGet();
          }
          exchange.sendResponseHeaders(status, body.length);
          if (stalled) {
            exchange.getResponseBody().flush();
            try {
              Thread.sleep(3000);
            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
            }
          }
          exchange.getResponseBody().write(body);
          exchange.close();
        });
    server.start();
    SyncProperties properties =
        new SyncProperties(
            "http://localhost:" + server.getAddress().getPort() + "/", "inf_sekret", false, false);
    CentralTrust trust = new CentralTrust(new CentralRootKey(ROOT.getPublic()), Clock.systemUTC());
    client = new CentralClient(properties, trust, mock(CentralLink.class));
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  @Test
  void officialCentralIsAcceptedAndTokenGoesOnlyAfterCheck() {
    assertThatCode(client::verifyCentral).doesNotThrowAnyException();
    assertThat(tokens).isEmpty();
    assertThat(client.send("POST", "/sync", null).status()).isEqualTo(200);
    assertThat(tokens).containsExactly("Bearer inf_sekret");
  }

  @Test
  void unsignedForeignAndReplayedAnswersAreRejected() {
    signed = false;
    assertThatThrownBy(client::verifyCentral).isInstanceOf(UntrustedCentralException.class);
    signed = true;
    issuer = CentralKeys.generate();
    assertThatThrownBy(client::verifyCentral).isInstanceOf(UntrustedCentralException.class);
    issuer = ROOT;
    fixedNonce = "a".repeat(32);
    assertThatThrownBy(client::verifyCentral).isInstanceOf(UntrustedCentralException.class);
    assertThat(tokens).isEmpty();
  }

  @Test
  void rejectedTokenAndMissingServerAreReported() {
    status = 401;
    assertThatThrownBy(() -> client.send("POST", "/sync", null))
        .isInstanceOf(CentralUnavailableException.class)
        .hasMessageContaining("token");
    server.stop(0);
    assertThatThrownBy(client::verifyCentral).isInstanceOf(CentralUnavailableException.class);
  }

  @Test
  void queriesReuseRecentCheckAndSignatureCoversParameters() {
    assertThat(client.query("/incidents?q=a%20b&page=1").status()).isEqualTo(200);
    assertThat(client.query("/incidents?q=c").status()).isEqualTo(200);
    assertThat(checks).hasValue(1);
    // Odpowiedź na inne pytanie jest odrzucana, a kolejne pytanie zaczyna się od sprawdzenia.
    signedPath = SignedExchange.BASE_PATH + "/incidents?q=c";
    assertThatThrownBy(() -> client.query("/incidents?q=d"))
        .isInstanceOf(CentralUnavailableException.class);
    signedPath = null;
    client.query("/incidents");
    assertThat(checks).hasValue(2);
  }

  @Test
  void queryDoesNotSendTokenToForeignServer() {
    issuer = CentralKeys.generate();
    assertThatThrownBy(() -> client.query("/incidents"))
        .isInstanceOf(CentralUnavailableException.class);
    assertThat(tokens).isEmpty();
  }

  @Test
  void queryDoesNotWaitForEndlessBody() {
    client.queryTimeout = Duration.ofMillis(300);
    client.verifyCentral();
    stalled = true;
    long start = System.nanoTime();
    assertThatThrownBy(() -> client.query("/incidents"))
        .isInstanceOf(CentralUnavailableException.class);
    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
  }

  @Test
  void addressMustBeSecure() {
    for (String url :
        List.of("http://centrala.example", "https://a:b@centrala.example", "ftp://x", "x")) {
      assertThatThrownBy(() -> new SyncProperties(url, "t", false, false))
          .isInstanceOf(IllegalArgumentException.class);
    }
    SyncProperties ok = new SyncProperties("https://centrala.example/", " t ", false, false);
    assertThat(ok.centralUrl()).isEqualTo("https://centrala.example");
    assertThat(ok.isConfigured()).isTrue();
    SyncProperties defaults = new SyncProperties("", "", false, false);
    assertThat(defaults.isConfigured()).isFalse();
    assertThat(defaults.centralUrl()).isEqualTo("https://incydenty.koder95.pl");
    assertThat(new SyncProperties(null, "t", false, false).isConfigured()).isTrue();
    assertThat(new SyncProperties("https://c.example", "inf_sekret", true, false).toString())
        .doesNotContain("inf_sekret");
  }
}
