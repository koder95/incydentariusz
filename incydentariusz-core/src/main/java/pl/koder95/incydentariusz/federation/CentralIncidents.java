package pl.koder95.incydentariusz.federation;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.incident.IncidentId;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Strona informatora: cudze incydenty pobierane z centrali w chwili wyświetlania (R-FED-6). Klasa
 * celowo nie ma dostępu do bazy, więc odpowiedzi nie da się tu zapisać.
 */
@Service
public class CentralIncidents {

  private final CentralClient client;
  private final CentralSync sync;
  private final SyncProperties properties;
  private final JsonMapper json = JsonMapper.builder().build();

  CentralIncidents(CentralClient client, CentralSync sync, SyncProperties properties) {
    this.client = client;
    this.sync = sync;
    this.properties = properties;
  }

  /** Czy ta instancja jest informatorem połączonym z centralą. */
  public boolean isAvailable() {
    return sync.isEnabled();
  }

  /** Strona incydentu w centrali; adres pochodzi z ustawień, nie z odpowiedzi. */
  public String url(String id) {
    return properties.centralUrl() + "/incidents/" + id;
  }

  /**
   * Wyszukuje incydenty innych instancji.
   *
   * @param filters filtry o nazwach jak w publicznym API; puste są pomijane
   * @throws CentralUnavailableException gdy centrala nie odpowiada albo nie jest oficjalna
   * @throws RuleViolationException gdy centrala nie przyjmuje filtra
   */
  public ForeignIncident.Page search(Map<String, String> filters, int page) {
    String query =
        filters.entrySet().stream()
            .filter(f -> f.getValue() != null && !f.getValue().isBlank())
            .map(f -> f.getKey() + "=" + URLEncoder.encode(f.getValue(), StandardCharsets.UTF_8))
            .collect(Collectors.joining("&", "?page=" + page + "&", ""));
    CentralClient.Reply reply = client.query("/incidents" + query);
    if (reply.status() == 400) {
      Object detail = read(reply, Map.class).get("detail");
      throw new RuleViolationException(
          detail == null ? "Centrala nie przyjęła filtra." : detail.toString());
    }
    return read(ok(reply), ForeignIncident.Page.class);
  }

  /**
   * Szczegóły cudzego incydentu; pusty wynik, gdy centrala go nie zna albo prowadzi go ta
   * instancja.
   *
   * @throws CentralUnavailableException gdy centrala nie odpowiada albo nie jest oficjalna
   */
  public Optional<ForeignIncident> find(IncidentId id) {
    CentralClient.Reply reply = client.query("/incidents/" + id.format());
    return reply.status() == 404
        ? Optional.empty()
        : Optional.of(read(ok(reply), ForeignIncident.class));
  }

  private static CentralClient.Reply ok(CentralClient.Reply reply) {
    if (reply.status() != 200) {
      throw new CentralUnavailableException("Centrala odpowiedziała HTTP " + reply.status() + ".");
    }
    return reply;
  }

  private <T> T read(CentralClient.Reply reply, Class<T> type) {
    try {
      return json.readValue(reply.body(), type);
    } catch (JacksonException e) {
      throw new CentralUnavailableException(
          "Odpowiedź centrali jest niezrozumiała. Zaktualizuj aplikację.");
    }
  }
}
