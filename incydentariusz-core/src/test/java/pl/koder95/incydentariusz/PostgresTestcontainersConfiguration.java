package pl.koder95.incydentariusz;

import java.time.Duration;
import java.util.Map;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Kontener PostgreSQL współdzielony przez testy integracyjne. */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresTestcontainersConfiguration {

  @Bean
  @ServiceConnection
  PostgreSQLContainer postgresContainer() {
    return testPostgres();
  }

  /**
   * PostgreSQL do testów: dane w tmpfs i bez fsync. Baza jest jednorazowa, a synchronizacja z
   * dyskiem na Docker Desktop (Windows) potrafi trwać ponad minutę.
   */
  public static PostgreSQLContainer testPostgres() {
    return new PostgreSQLContainer("postgres:17-alpine")
        .withEnv("POSTGRES_INITDB_ARGS", "--no-sync")
        .withTmpFs(Map.of("/var/lib/postgresql/data", "rw"))
        .withCommand("postgres", "-c", "fsync=off", "-c", "full_page_writes=off")
        .withStartupTimeout(Duration.ofMinutes(3));
  }
}
