package pl.koder95.incydentariusz.web.view;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import pl.koder95.incydentariusz.incident.Diagnosis;
import pl.koder95.incydentariusz.incident.IocType;
import pl.koder95.incydentariusz.incident.TimelineEntryType;
import pl.koder95.incydentariusz.web.view.Views.Option;

/**
 * Okna edycji osi czasu, IoC i źródeł: jedno do dodawania i po jednym na wpis. Budowane tylko dla
 * osób, które mogą edytować incydent.
 */
@Component
public class DiagnosisForms {

  /** Sekcje strony: część adresu formularza i zarazem kotwica. */
  public static final String TIMELINE = "timeline";

  public static final String IOCS = "iocs";
  public static final String REFERENCES = "references";

  private final ViewMapper views;
  private final Clock clock;

  DiagnosisForms(ViewMapper views, Clock clock) {
    this.views = views;
    this.clock = clock;
  }

  /** Klucz okna: {@code timeline-new} albo {@code timeline-17}. */
  public static String key(String section, Long item) {
    return section + "-" + (item == null ? "new" : item);
  }

  /**
   * Formularz odrzucony przez serwis.
   *
   * @param key okno, które ma się otworzyć ponownie
   * @param values wpisane wartości
   * @param error powód odrzucenia
   */
  public record Rejected(String key, Map<String, String> values, String error) {}

  /**
   * Okno edycji. Wartości pól są puste, a nie {@code null}, żeby szablon ich nie pomijał.
   *
   * @param key identyfikator okna
   * @param action adres zapisu; usuwanie ma dopisane {@code /delete}
   * @param isNew czy okno dodaje wpis
   * @param error powód odrzucenia albo {@code null}; takie okno otwiera się samo
   * @param options fazy osi czasu albo rodzaje IoC
   */
  public record Form(
      String key,
      String action,
      boolean isNew,
      String error,
      List<Option> options,
      String on,
      String time,
      String text,
      String value,
      String note,
      String label,
      String url) {}

  public List<Form> timeline(String publicId, Diagnosis diagnosis, Rejected rejected) {
    List<Form> forms = new ArrayList<>();
    forms.add(
        form(
            publicId,
            TIMELINE,
            null,
            Map.of(
                "type",
                "ANALYSIS",
                "on",
                views.day(clock.instant()).toString(),
                "time",
                views.time(clock.instant()).toString()),
            rejected));
    diagnosis
        .timeline()
        .forEach(e ->
            forms.add(
                form(
                    publicId,
                    TIMELINE,
                    e.getId(),
                    Map.of(
                        "type", e.getType().name(),
                        "on", views.day(e.getOccurredAt()).toString(),
                        "time", e.isDateOnly() ? "" : views.time(e.getOccurredAt()).toString(),
                        "text", e.getTextMd()),
                    rejected)));
    return forms;
  }

  public List<Form> iocs(String publicId, Diagnosis diagnosis, Rejected rejected) {
    List<Form> forms = new ArrayList<>();
    forms.add(form(publicId, IOCS, null, Map.of(), rejected));
    diagnosis
        .iocs()
        .forEach(i ->
            forms.add(
                form(
                    publicId,
                    IOCS,
                    i.getId(),
                    Map.of(
                        "type", i.getType().name(),
                        "value", i.getValue(),
                        "note", i.getNote() == null ? "" : i.getNote()),
                    rejected)));
    return forms;
  }

  public List<Form> references(String publicId, Diagnosis diagnosis, Rejected rejected) {
    List<Form> forms = new ArrayList<>();
    forms.add(form(publicId, REFERENCES, null, Map.of(), rejected));
    diagnosis
        .references()
        .forEach(r ->
            forms.add(
                form(
                    publicId,
                    REFERENCES,
                    r.getId(),
                    Map.of("label", r.getLabel(), "url", r.getUrl()),
                    rejected)));
    return forms;
  }

  private static Form form(
      String publicId, String section, Long item, Map<String, String> current, Rejected rejected) {
    String key = key(section, item);
    boolean again = rejected != null && rejected.key().equals(key);
    Map<String, String> v = again ? rejected.values() : current;
    String type = v.getOrDefault("type", "");
    return new Form(
        key,
        "/incidents/" + publicId + "/" + section + (item == null ? "" : "/" + item),
        item == null,
        again ? rejected.error() : null,
        switch (section) {
          case TIMELINE ->
              Arrays.stream(TimelineEntryType.values())
                  .map(t -> new Option(t.name(), Chip.of(t).label(), t.name().equals(type)))
                  .toList();
          case IOCS ->
              Arrays.stream(IocType.values())
                  .map(t -> new Option(t.name(), label(t), t.name().equals(type)))
                  .toList();
          default -> List.of();
        },
        v.getOrDefault("on", ""),
        v.getOrDefault("time", ""),
        v.getOrDefault("text", ""),
        v.getOrDefault("value", ""),
        v.getOrDefault("note", ""),
        v.getOrDefault("label", ""),
        v.getOrDefault("url", ""));
  }

  /** Polska nazwa rodzaju IoC. */
  static String label(IocType type) {
    return switch (type) {
      case IP -> "Adres IP";
      case DOMAIN -> "Domena";
      case URL -> "URL";
      case FILE_HASH -> "Skrót pliku";
      case IDENTITY -> "Tożsamość";
      case FILE -> "Plik";
      case OTHER -> "Inny";
    };
  }
}
