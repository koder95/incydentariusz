package pl.koder95.incydentariusz.account;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Testcontainers;
import pl.koder95.incydentariusz.PostgresTestcontainersConfiguration;
import pl.koder95.incydentariusz.TestData;
import pl.koder95.incydentariusz.common.Retention;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;
import pl.koder95.incydentariusz.user.Role;

/** Każdy rodzaj danych tuż przed terminem zostaje, a tuż po nim znika. */
@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
@Transactional
class RetentionJobIT {

  private static final Duration MARGIN = Duration.ofMinutes(1);

  @Autowired AppUserRepository users;
  @Autowired JdbcClient jdbc;

  private final Instant start = Instant.now();

  @Test
  void unconfirmedAccountsDisappearAfterAWeek() {
    AppUser unconfirmed = user(false);
    AppUser confirmed = user(true);
    AppUser retrying = user(false);
    Instant deadline = start.plus(Duration.ofDays(Retention.UNCONFIRMED_ACCOUNT_DAYS));
    link(retrying, deadline.plus(Duration.ofHours(2)));

    runAt(deadline.minus(MARGIN));
    assertThat(exists(unconfirmed)).isTrue();
    runAt(deadline.plus(MARGIN));
    assertThat(exists(unconfirmed)).isFalse();
    assertThat(exists(confirmed)).isTrue();
    assertThat(exists(retrying)).as("ze świeżym linkiem").isTrue();
  }

  @Test
  void unconfirmedAccountInUseStaysAndDoesNotStopTheRest() {
    AppUser owner = user(false);
    AppUser unused = user(false);
    jdbc.sql(
            "insert into reserved_slug (slug, owner_user_id, created_at) values (:slug, :owner, now())")
        .param("slug", TestData.uniqueSlug())
        .param("owner", owner.getId())
        .update();

    runAt(start.plus(Duration.ofDays(Retention.UNCONFIRMED_ACCOUNT_DAYS)).plus(MARGIN));

    assertThat(exists(owner)).isTrue();
    assertThat(exists(unused)).isFalse();
  }

  @Test
  void expiredLinksDisappearAfterADay() {
    AppUser user = user(true);
    link(user, start);
    runAt(start.plus(Duration.ofDays(1)).minus(MARGIN));
    assertThat(links(user)).isEqualTo(1);
    runAt(start.plus(Duration.ofDays(1)).plus(MARGIN));
    assertThat(links(user)).isZero();
  }

  @Test
  void mailsDisappearAfterAMonth() {
    String recipient = TestData.uniqueSlug() + "@example.test";
    jdbc.sql(
            """
            insert into outbox_email (recipient, subject, body, status, next_attempt_at, created_at)
            values (:email, 'x', 'x', 'SENT', now(), :now)
            """)
        .param("email", recipient)
        .param("now", Timestamp.from(start))
        .update();
    Instant deadline = start.plus(Duration.ofDays(Retention.EMAIL_DAYS));
    runAt(deadline.minus(MARGIN));
    assertThat(mails(recipient)).isEqualTo(1);
    runAt(deadline.plus(MARGIN));
    assertThat(mails(recipient)).isZero();
  }

  @Test
  void contentReportsDisappearThreeYearsAfterDecision() {
    String path = "/orgs/" + TestData.uniqueSlug();
    for (boolean decided : new boolean[] {true, false}) {
      jdbc.sql(
              """
              insert into content_report
                (path, reason, explanation, created_at, decision, justification, decided_at)
              values (:path, 'OTHER', 'x', :now, case when :decided then 'DISMISSED' end,
                case when :decided then 'x' end, case when :decided then cast(:now as timestamptz) end)
              """)
          .param("path", path)
          .param("now", Timestamp.from(start))
          .param("decided", decided)
          .update();
    }
    Instant deadline =
        start.atZone(ZoneOffset.UTC).plusYears(Retention.CONTENT_REPORT_YEARS).toInstant();
    runAt(deadline.minus(MARGIN));
    assertThat(reports(path)).isEqualTo(2);
    runAt(deadline.plus(MARGIN));
    // Nierozpatrzone czeka dalej.
    assertThat(reports(path)).isEqualTo(1);
  }

  private int reports(String path) {
    return count("select count(*) from content_report where path = :v", path);
  }

  private void runAt(Instant now) {
    new RetentionJob(jdbc, Clock.fixed(now, ZoneOffset.UTC)).run();
  }

  private AppUser user(boolean confirmed) {
    AppUser user =
        new AppUser(TestData.uniqueSlug() + "@example.test", "Osoba", Role.READER, start);
    if (confirmed) {
      user.verifyEmail(start);
    }
    return users.saveAndFlush(user);
  }

  private void link(AppUser user, Instant expires) {
    jdbc.sql(
            """
            insert into email_verification (token_hash, user_id, expires_at, created_at)
            values (:hash, :id, :expires, :now)
            """)
        .param("hash", TestData.uniqueSlug())
        .param("id", user.getId())
        .param("expires", Timestamp.from(expires))
        .param("now", Timestamp.from(start))
        .update();
  }

  private boolean exists(AppUser user) {
    return count("select count(*) from app_user where id = :v", user.getId()) == 1;
  }

  private int links(AppUser user) {
    return count("select count(*) from email_verification where user_id = :v", user.getId());
  }

  private int mails(String recipient) {
    return count("select count(*) from outbox_email where recipient = :v", recipient);
  }

  private int count(String sql, Object value) {
    return jdbc.sql(sql).param("v", value).query(Integer.class).single();
  }
}
