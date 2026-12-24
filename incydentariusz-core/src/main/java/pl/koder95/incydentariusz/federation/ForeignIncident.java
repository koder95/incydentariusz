package pl.koder95.incydentariusz.federation;

import java.time.Instant;
import java.util.List;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.incident.Severity;

/**
 * Cudzy incydent, który centrala pokazuje informatorowi (R-FED-6). Zawiera tylko to, co widzi gość
 * centrali. Informator wyświetla go i nigdzie nie zapisuje.
 *
 * @param source numer {@code INF-NNNN} instancji prowadzącej albo {@code null}, gdy prowadzi go
 *     centrala; tylko dla administracji (R-ROLE-6)
 * @param categories nazwy kategorii
 * @param affected nazwy dodatkowych podmiotów
 * @param content treść; bez rewizji, powiązań i informacji o załącznikach
 */
public record ForeignIncident(
    String id,
    String source,
    String organizationName,
    List<String> categories,
    List<String> affected,
    IncidentMessage content) {

  public ForeignIncident {
    categories = categories == null ? List.of() : List.copyOf(categories);
    affected = affected == null ? List.of() : List.copyOf(affected);
  }

  /** Wiersz listy; {@code source} jak w {@link ForeignIncident}. */
  public record Row(
      String id,
      String source,
      String title,
      Severity severity,
      IncidentStatus status,
      String organizationName,
      String groupName,
      Instant detectedAt,
      Boolean detectedDateOnly) {}

  /**
   * Strona listy.
   *
   * @param page numer strony od zera
   */
  public record Page(List<Row> items, int page, int size, long totalItems) {
    public Page {
      items = items == null ? List.of() : List.copyOf(items);
    }
  }
}
