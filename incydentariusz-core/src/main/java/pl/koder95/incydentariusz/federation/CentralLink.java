package pl.koder95.incydentariusz.federation;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Zapamiętany stan połączenia informatora z centralą. */
@Component
public class CentralLink {

  private final JdbcClient jdbc;
  private final CentralRootKey root;
  private final Clock clock;

  CentralLink(JdbcClient jdbc, CentralRootKey root, Clock clock) {
    this.jdbc = jdbc;
    this.root = root;
    this.clock = clock;
  }

  /**
   * Stan połączenia.
   *
   * @param informant numer nadany przez centralę; {@code null} przed pierwszym połączeniem
   * @param error przyczyna niepowodzenia ostatniego przebiegu; {@code null}, gdy się udał
   */
  public record State(String informant, Instant attemptAt, Instant successAt, String error) {}

  @Transactional(readOnly = true)
  public State state() {
    return jdbc.sql(
            """
            select informant_code, last_attempt_at, last_success_at, last_error
            from central_link where id = 1
            """)
        .query((rs, n) ->
            new State(
                rs.getString(1),
                instant(rs.getTimestamp(2)),
                instant(rs.getTimestamp(3)),
                rs.getString(4)))
        .single();
  }

  /** Najnowsze upoważnienie centrali widziane przez tę instancję albo {@code null}. */
  CentralAuthorization authorization() {
    String encoded =
        jdbc.sql("select coalesce(central_authorization, '') from central_link where id = 1")
            .query(String.class)
            .single();
    return encoded.isEmpty() ? null : CentralAuthorization.read(encoded, root.key());
  }

  void remember(CentralAuthorization authorization) {
    jdbc.sql("update central_link set central_authorization = :value where id = 1")
        .param("value", authorization.encoded())
        .update();
  }

  /** Po zmianie adresu centrali albo zakresu udostępniania wszystko trzeba wysłać od nowa. */
  @Transactional
  void useSettings(String settings) {
    int changed =
        jdbc.sql(
                """
                update central_link set settings = :settings
                where id = 1 and settings is distinct from :settings
                """)
            .param("settings", settings)
            .update();
    if (changed > 0) {
      jdbc.sql(
              """
              update central_outbox set change_no = change_no + 1, content_hash = null,
                attempts = 0, next_attempt_at = :now
              """)
          .param("now", Timestamp.from(clock.instant()))
          .update();
    }
  }

  void succeeded(String informant) {
    jdbc.sql(
            """
            update central_link set informant_code = :code, last_attempt_at = :now,
              last_success_at = :now, last_error = null where id = 1
            """)
        .param("code", informant)
        .param("now", Timestamp.from(clock.instant()))
        .update();
  }

  void failed(String error) {
    jdbc.sql("update central_link set last_attempt_at = :now, last_error = :error where id = 1")
        .param("now", Timestamp.from(clock.instant()))
        .param("error", error)
        .update();
  }

  static Instant instant(Timestamp value) {
    return value == null ? null : value.toInstant();
  }
}
