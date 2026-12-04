package pl.koder95.incydentariusz;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Sprawdza, że changelog Liquibase wykonuje się na prawdziwym PostgreSQL. */
@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class LiquibaseMigrationIT {

  @Autowired JdbcTemplate jdbc;

  @Test
  void liquibaseCreatesItsChangelogTable() {
    Integer tables =
        jdbc.queryForObject(
            "select count(*) from information_schema.tables where table_name = 'databasechangelog'",
            Integer.class);
    assertThat(tables).isEqualTo(1);
  }
}
