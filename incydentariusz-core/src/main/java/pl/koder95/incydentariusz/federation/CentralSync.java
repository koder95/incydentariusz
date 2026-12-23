package pl.koder95.incydentariusz.federation;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.incident.AffectedRuling;
import pl.koder95.incydentariusz.incident.AffectedService;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Synchronizacja informatora z centralą (R-FED-4). Połączenie zawsze rozpoczyna informator, także
 * wtedy, gdy nie ma nic do wysłania.
 */
@Service
public class CentralSync {

  /** Najwięcej incydentów w jednym przebiegu; reszta czeka na następny. */
  static final int BATCH = 50;

  private static final Logger log = LoggerFactory.getLogger(CentralSync.class);

  private final IncydentariuszProperties instance;
  private final SyncProperties properties;
  private final CentralClient client;
  private final CentralLink link;
  private final CentralOutbox outbox;
  private final AffectedService affected;
  private final JsonMapper json = JsonMapper.builder().build();
  private final ReentrantLock running = new ReentrantLock();

  CentralSync(
      IncydentariuszProperties instance,
      SyncProperties properties,
      CentralClient client,
      CentralLink link,
      CentralOutbox outbox,
      AffectedService affected) {
    this.instance = instance;
    this.properties = properties;
    this.client = client;
    this.link = link;
    this.outbox = outbox;
    this.affected = affected;
  }

  /** Czy ta instancja jest informatorem z ustawionym adresem centrali i tokenem. */
  public boolean isEnabled() {
    return !instance.isCentral() && properties.isConfigured();
  }

  /**
   * Wykonuje jeden przebieg: sprawdza centralę, stosuje jej decyzje i wysyła zmienione incydenty.
   * Wywołany w trakcie innego przebiegu nic nie robi.
   *
   * @return czy przebieg się udał
   */
  @Scheduled(
      fixedDelayString = "${incydentariusz.sync.interval:PT1M}",
      initialDelayString = "${incydentariusz.sync.interval:PT1M}")
  public boolean run() {
    if (!isEnabled() || !running.tryLock()) {
      return false;
    }
    try {
      link.useSettings(properties.fingerprint());
      client.verifyCentral();
      SyncReply reply = check();
      reply.rulings().forEach(this::apply);
      for (long incident : outbox.due(reply.organizations(), BATCH)) {
        try {
          outbox.prepare(incident).ifPresent(this::push);
        } catch (CentralUnavailableException | UntrustedCentralException e) {
          throw e;
        } catch (RuntimeException e) {
          // Jeden wadliwy incydent nie może zatrzymać wysyłania pozostałych.
          log.error("Nie przygotowano incydentu {} do wysłania.", incident, e);
          outbox.postpone(incident, "Błąd przygotowania treści. Szczegóły są w dzienniku serwera.");
        }
      }
      link.succeeded(reply.informant());
      return true;
    } catch (CentralUnavailableException | UntrustedCentralException e) {
      log.warn("Synchronizacja z centralą nie powiodła się: {}", e.getMessage());
      link.failed(e.getMessage());
      return false;
    } catch (RuntimeException e) {
      log.error("Synchronizacja z centralą przerwana błędem.", e);
      link.failed("Błąd wewnętrzny. Szczegóły są w dzienniku serwera.");
      return false;
    } finally {
      running.unlock();
    }
  }

  private SyncReply check() {
    CentralClient.Reply reply = client.send("POST", "/sync", null);
    if (reply.status() != 200) {
      throw new CentralUnavailableException("Centrala odpowiedziała HTTP " + reply.status() + ".");
    }
    try {
      return json.readValue(reply.body(), SyncReply.class);
    } catch (JacksonException e) {
      throw new CentralUnavailableException(
          "Odpowiedź centrali jest niezrozumiała. Zaktualizuj aplikację.");
    }
  }

  /** Jedna wadliwa decyzja nie zatrzymuje pozostałych ani wysyłania. */
  private void apply(AffectedRuling ruling) {
    try {
      affected.apply(ruling);
    } catch (RuntimeException e) {
      log.warn("Nie zastosowano decyzji centrali o {}.", ruling.incident(), e);
    }
  }

  private void push(CentralOutbox.Prepared item) {
    CentralClient.Reply reply = client.send("PUT", "/incidents/" + item.publicId(), item.body());
    if (reply.status() == 200) {
      outbox.sent(item);
      return;
    }
    outbox.refused(item, reason(reply));
    if (reply.status() >= 500) {
      throw new CentralUnavailableException("Centrala odpowiedziała HTTP " + reply.status() + ".");
    }
  }

  private String reason(CentralClient.Reply reply) {
    String detail = null;
    try {
      Map<?, ?> problem =
          json.readValue(new String(reply.body(), StandardCharsets.UTF_8), Map.class);
      detail = Optional.ofNullable(problem.get("detail")).map(Object::toString).orElse(null);
    } catch (JacksonException e) {
      // Zostaje sam kod odpowiedzi.
    }
    String text = "HTTP " + reply.status() + (detail == null ? "" : ": " + detail);
    return text.substring(0, Math.min(text.length(), 1000));
  }
}
