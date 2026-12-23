package pl.koder95.incydentariusz.federation;

import java.util.List;
import java.util.UUID;
import pl.koder95.incydentariusz.incident.IncidentDetails;

/**
 * Żądanie utworzenia incydentu, które informator pobiera z centrali (R-FED-8). Wysyłane jako JSON,
 * więc nazw składowych, także w {@link IncidentDetails}, nie wolno zmieniać.
 *
 * @param id stały numer żądania; po nim informator rozpoznaje ponownie pobrane
 * @param organization slug organizacji
 * @param group slug grupy albo {@code null}, gdy centrala nie zna żadnej
 * @param detailsHidden czy szczegóły mają być ukryte (R-INC-8)
 */
public record IncidentRequest(
    UUID id, String organization, String group, IncidentDetails details, boolean detailsHidden) {

  /** Odpowiedź centrali na pobranie żądań. */
  public record Page(List<IncidentRequest> requests) {
    public Page {
      requests = requests == null ? List.of() : List.copyOf(requests);
    }
  }

  /**
   * Odpowiedź informatora: numer utworzonego szkicu albo odmowa.
   *
   * @param publicId nadany identyfikator; {@code null} przy odmowie
   * @param note przyczyna odmowy albo informacja, czego nie dało się przenieść
   * @param groups przy odmowie: grupy, do których można zgłaszać
   */
  public record Answer(String publicId, String note, List<Group> groups) {
    public Answer {
      groups = groups == null ? List.of() : List.copyOf(groups);
    }
  }

  /** Grupa incydentów organizacji. */
  public record Group(String slug, String name) {}
}
