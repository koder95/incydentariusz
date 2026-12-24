package pl.koder95.incydentariusz.account;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.Retention;

/** Codziennie usuwa dane, których okres przechowywania minął (R-LAW-5). */
@Component
public class RetentionJob {

  private static final Logger log = LoggerFactory.getLogger(RetentionJob.class);

  private final JdbcClient jdbc;
  private final Clock clock;

  RetentionJob(JdbcClient jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  /**
   * Usuwa przeterminowane dane.
   *
   * @return liczba usuniętych wierszy według rodzaju danych
   */
  @Scheduled(initialDelayString = "PT15M", fixedDelayString = "PT24H")
  @Transactional
  public Map<String, Integer> run() {
    Instant now = clock.instant();
    Instant links = now.minus(Duration.ofDays(Retention.EXPIRED_LINK_DAYS));
    Map<String, Integer> removed = new LinkedHashMap<>();
    // Świeży link oznacza, że osoba ponowiła rejestrację i jeszcze może ją dokończyć.
    // Konto z przypisaną rolą albo treścią zostaje: nie może zatrzymać reszty czyszczenia.
    removed.put(
        "konta",
        delete(
            """
            delete from app_user u where email_verified_at is null and deleted_at is null
              and role = 'READER' and created_at < :limit
              and not exists (select 1 from email_verification v
                where v.user_id = u.id and v.expires_at > :now)
              and not exists (select 1 from organization o where o.owner_user_id = u.id)
              and not exists (select 1 from organization_member m where m.user_id = u.id)
              and not exists (select 1 from reserved_slug r where r.owner_user_id = u.id)
              and not exists (select 1 from incident i where i.author_id = u.id)
            """,
            now.minus(Duration.ofDays(Retention.UNCONFIRMED_ACCOUNT_DAYS)),
            now));
    int expired = 0;
    for (String table : new String[] {"email_verification", "password_reset", "email_change"}) {
      expired += delete("delete from " + table + " where expires_at < :limit", links, null);
    }
    removed.put("linki", expired);
    removed.put(
        "e-maile",
        delete(
            "delete from outbox_email where created_at < :limit",
            now.minus(Duration.ofDays(Retention.EMAIL_DAYS)),
            null));
    removed.put(
        "powiadomienia",
        delete(
            "delete from notification where created_at < :limit",
            now.atZone(ZoneOffset.UTC).minusMonths(Retention.NOTIFICATION_MONTHS).toInstant(),
            null));
    removed.put(
        "zgłoszenia treści",
        delete(
            "delete from content_report where decided_at < :limit",
            now.atZone(ZoneOffset.UTC).minusYears(Retention.CONTENT_REPORT_YEARS).toInstant(),
            null));
    if (removed.values().stream().anyMatch(n -> n > 0)) {
      log.info("Usunięto dane po okresie przechowywania: {}.", removed);
    }
    return removed;
  }

  private int delete(String sql, Instant limit, Instant now) {
    JdbcClient.StatementSpec statement = jdbc.sql(sql).param("limit", Timestamp.from(limit));
    return (now == null ? statement : statement.param("now", Timestamp.from(now))).update();
  }
}
