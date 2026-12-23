package pl.koder95.incydentariusz;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Pełny start aplikacji na prawdziwym PostgreSQL: Liquibase, health i strona główna. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
class ApplicationIT {

  @Container @ServiceConnection
  static PostgreSQLContainer postgres =
      new PostgreSQLContainer("postgres:17-alpine")
          // Baza jednorazowa: tmpfs i bez fsync (szybki start na Docker Desktop).
          .withEnv("POSTGRES_INITDB_ARGS", "--no-sync")
          .withTmpFs(java.util.Map.of("/var/lib/postgresql/data", "rw"))
          .withCommand("postgres", "-c", "fsync=off", "-c", "full_page_writes=off")
          .withStartupTimeout(java.time.Duration.ofMinutes(3));

  @LocalServerPort int port;

  private final HttpClient http = HttpClient.newHttpClient();

  private HttpResponse<String> get(String path) throws Exception {
    var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build();
    return http.send(request, HttpResponse.BodyHandlers.ofString());
  }

  @Test
  void healthIsUp() throws Exception {
    var response = get("/actuator/health");
    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body()).contains("\"status\":\"UP\"");
  }

  @Test
  void homePageAndStylesheetAreServed() throws Exception {
    assertThat(get("/").statusCode()).isEqualTo(200);
    var css = get("/css/app.css");
    assertThat(css.statusCode()).isEqualTo(200);
    assertThat(css.body()).contains("--color-primary");
  }

  /** Tylko prawdziwy serwer: strona błędu powstaje z żądania, którego nie udało się odczytać. */
  @Test
  void tooLargeUploadGetsReadableErrorPage() throws Exception {
    var request =
        HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + "/incidents/INC-A-B-2026-0001/attachments"))
            .header("Content-Type", "multipart/form-data; boundary=x")
            .header("Accept", "text/html")
            .POST(HttpRequest.BodyPublishers.ofByteArray(new byte[13 * 1024 * 1024]))
            .build();
    var response = http.send(request, HttpResponse.BodyHandlers.ofString());
    assertThat(response.statusCode()).isEqualTo(413);
    assertThat(response.body()).contains("Plik jest za duży", "</html>");
  }
}
