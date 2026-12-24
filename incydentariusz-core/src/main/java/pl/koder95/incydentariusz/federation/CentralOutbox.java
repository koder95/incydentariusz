package pl.koder95.incydentariusz.federation;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.incident.IncidentService;
import tools.jackson.databind.json.JsonMapper;

/**
 * Incydenty czekające na wysłanie do centrali. Wiersze oznaczają wyzwalacze w bazie, w transakcji
 * zmiany, więc żadna droga edycji nie może ich pominąć. Szkice nigdy tu nie trafiają, a zablokowane
 * czekają na zdjęcie blokady.
 */
@Component
public class CentralOutbox {

  private static final Duration LONGEST_PAUSE = Duration.ofHours(1);

  private final JdbcClient jdbc;
  private final IncidentService incidents;
  private final IncidentMessages messages;
  private final Clock clock;
  private final JsonMapper json = JsonMapper.builder().build();

  CentralOutbox(
      JdbcClient jdbc, IncidentService incidents, IncidentMessages messages, Clock clock) {
    this.jdbc = jdbc;
    this.incidents = incidents;
    this.messages = messages;
    this.clock = clock;
  }

  /**
   * Incydent czekający na wysłanie.
   *
   * @param error przyczyna ostatniej odmowy albo {@code null}
   */
  public record Waiting(String publicId, String title, int attempts, String error) {}

  /** Przygotowana treść; {@code changeNo} mówi, które zmiany obejmuje. */
  record Prepared(long incidentId, String publicId, long changeNo, int revision, byte[] body) {}

  @Transactional(readOnly = true)
  public List<Waiting> waiting(int limit) {
    return jdbc.sql(
            """
            select i.public_id, i.title, b.attempts, b.last_error
            from central_outbox b join incident i on i.id = b.incident_id
            where b.change_no > b.handled_change_no and i.blocked_at is null
            order by b.last_error is null, b.next_attempt_at, i.id limit :limit
            """)
        .param("limit", limit)
        .query(
            (rs, n) -> new Waiting(rs.getString(1), rs.getString(2), rs.getInt(3), rs.getString(4)))
        .list();
  }

  @Transactional(readOnly = true)
  public long countWaiting() {
    return jdbc.sql(
            """
            select count(*) from central_outbox b join incident i on i.id = b.incident_id
            where b.change_no > b.handled_change_no and i.blocked_at is null
            """)
        .query(Long.class)
        .single();
  }

  /** Incydenty wskazanych organizacji, na które przyszła pora. */
  @Transactional(readOnly = true)
  List<Long> due(List<String> organizations, int limit) {
    if (organizations.isEmpty()) {
      return List.of();
    }
    return jdbc.sql(
            """
            select b.incident_id from central_outbox b
            join incident i on i.id = b.incident_id
            join organization o on o.id = i.owner_organization_id
            where b.change_no > b.handled_change_no and b.next_attempt_at <= :now
              and o.slug in (:organizations) and i.blocked_at is null
            order by b.next_attempt_at, b.incident_id limit :limit
            """)
        .param("now", Timestamp.from(clock.instant()))
        .param("organizations", organizations)
        .param("limit", limit)
        .query(Long.class)
        .list();
  }

  /**
   * Buduje treść do wysłania. Blokada wiersza powoduje, że trwająca zmiana incydentu albo jest już
   * w treści, albo oznaczy go ponownie.
   *
   * @return pusty wynik, gdy centrala ma już dokładnie tę treść
   */
  @Transactional
  Optional<Prepared> prepare(long incidentId) {
    record Row(String publicId, long changeNo, int revision, int sentRevision, String hash) {}
    Row row =
        jdbc.sql(
                """
                select i.public_id, b.change_no, b.revision, b.sent_revision, b.content_hash
                from central_outbox b join incident i on i.id = b.incident_id
                where b.incident_id = :id for update of b
                """)
            .param("id", incidentId)
            .query((rs, n) ->
                new Row(
                    rs.getString(1), rs.getLong(2), rs.getInt(3), rs.getInt(4), rs.getString(5)))
            .single();
    IncidentMessage message = messages.of(incidents.get(IncidentId.parse(row.publicId())));
    String hash = InformantService.hash(json.writeValueAsString(message));
    int revision = row.revision();
    if (!hash.equals(row.hash())) {
      revision++;
      jdbc.sql("update central_outbox set revision = :r, content_hash = :h where incident_id = :id")
          .param("r", revision)
          .param("h", hash)
          .param("id", incidentId)
          .update();
    } else if (revision == row.sentRevision()) {
      handled(incidentId, row.changeNo());
      return Optional.empty();
    }
    byte[] body =
        json.writeValueAsString(message.withRevision(revision)).getBytes(StandardCharsets.UTF_8);
    return Optional.of(new Prepared(incidentId, row.publicId(), row.changeNo(), revision, body));
  }

  @Transactional
  void sent(Prepared item) {
    jdbc.sql(
            """
            update central_outbox set sent_revision = :revision, sent_at = :now
            where incident_id = :id
            """)
        .param("revision", item.revision())
        .param("now", Timestamp.from(clock.instant()))
        .param("id", item.incidentId())
        .update();
    handled(item.incidentId(), item.changeNo());
  }

  /** Centrala odmówiła; kolejna próba po coraz dłuższej przerwie. */
  @Transactional
  void refused(Prepared item, String error) {
    postpone(item.incidentId(), error);
  }

  @Transactional
  void postpone(long incidentId, String error) {
    int attempts =
        jdbc.sql("select attempts from central_outbox where incident_id = :id for update")
            .param("id", incidentId)
            .query(Integer.class)
            .single();
    Duration pause = Duration.ofMinutes(1L << Math.min(attempts, 6));
    Instant next = clock.instant().plus(pause.compareTo(LONGEST_PAUSE) > 0 ? LONGEST_PAUSE : pause);
    jdbc.sql(
            """
            update central_outbox set attempts = attempts + 1, next_attempt_at = :next,
              last_error = :error where incident_id = :id
            """)
        .param("next", Timestamp.from(next))
        .param("error", error)
        .param("id", incidentId)
        .update();
  }

  private void handled(long incidentId, long changeNo) {
    jdbc.sql(
            """
            update central_outbox set handled_change_no = :change, attempts = 0, last_error = null
            where incident_id = :id
            """)
        .param("change", changeNo)
        .param("id", incidentId)
        .update();
  }
}
