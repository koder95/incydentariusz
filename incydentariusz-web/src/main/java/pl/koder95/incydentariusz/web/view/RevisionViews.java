package pl.koder95.incydentariusz.web.view;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentSnapshot;
import pl.koder95.incydentariusz.incident.IncidentSnapshot.Named;
import pl.koder95.incydentariusz.incident.LeakedData;
import pl.koder95.incydentariusz.incident.Revision;
import pl.koder95.incydentariusz.incident.RevisionEntry;
import pl.koder95.incydentariusz.incident.RevisionField;
import pl.koder95.incydentariusz.incident.RevisionKind;

/** Modele historii zmian incydentu. */
@Component
public class RevisionViews {

  private final ViewMapper views;

  RevisionViews(ViewMapper views) {
    this.views = views;
  }

  /**
   * Rewizja z treścią, dla zespołu.
   *
   * @param previousUrl wcześniejsza rewizja albo {@code null}
   * @param nextUrl późniejsza rewizja albo {@code null}
   */
  public record RevisionPage(
      int number,
      String at,
      String author,
      String change,
      String previousUrl,
      String nextUrl,
      List<Field> fields) {}

  /**
   * Pole treści jako tekst, bez interpretowania Markdownu.
   *
   * @param changed czy zmieniło się w tej rewizji
   * @param before wartość przed zmianą; pusta, gdy jej nie było
   * @param value wartość po zmianie; pusta, gdy jej nie ma
   */
  public record Field(String label, boolean changed, String before, String value) {}

  /** Pozycje z numerami i odnośnikami do treści, dla zespołu. */
  public List<Views.Revision> forTeam(Incident incident, List<RevisionEntry> entries) {
    return entries.stream()
        .map(e ->
            new Views.Revision(
                "r" + e.number(),
                views.display(e.at()),
                e.author() == null ? "" : e.author(),
                change(e),
                url(incident, e.number())))
        .toList();
  }

  /**
   * Pozycje dla osób spoza zespołu. Bez numerów, bo luka w numeracji zdradzałaby niepubliczne
   * rewizje.
   */
  public List<Views.Revision> forPublic(List<RevisionEntry> entries) {
    return entries.stream()
        .map(e -> new Views.Revision(null, views.display(e.at()), "", change(e), null))
        .toList();
  }

  public RevisionPage page(Incident incident, Revision revision) {
    RevisionEntry e = revision.entry();
    IncidentSnapshot before = revision.previous();
    return new RevisionPage(
        e.number(),
        views.display(e.at()),
        e.author() == null ? "" : e.author(),
        change(e),
        before == null ? null : url(incident, e.number() - 1),
        revision.last() ? null : url(incident, e.number() + 1),
        Arrays.stream(RevisionField.values())
            .map(f -> {
              boolean changed = e.changed().contains(f);
              return new Field(
                  label(f),
                  changed,
                  changed && before != null ? value(f, before) : "",
                  value(f, revision.content()));
            })
            .filter(f -> f.changed() || !f.value().isEmpty())
            .toList());
  }

  private static String url(Incident incident, int number) {
    return "/incidents/" + incident.getPublicId() + "/revisions/" + number;
  }

  private static String change(RevisionEntry e) {
    if (e.kind() == RevisionKind.CREATED) {
      return "Utworzono szkic";
    }
    if (e.kind() == RevisionKind.BASELINE) {
      return "Początek historii zmian";
    }
    if (e.kind() == RevisionKind.ERASED) {
      return "Administracja usunęła treść: "
          + e.changed().stream()
              .map(f -> label(f).toLowerCase(java.util.Locale.ROOT))
              .collect(Collectors.joining(", "));
    }
    if (e.changed().equals(List.of(RevisionField.STATUS))) {
      return "Status: " + Chip.of(e.status()).label();
    }
    if (e.changed().equals(List.of(RevisionField.VISIBILITY))) {
      return e.detailsHidden() ? "Ukryto szczegóły" : "Odsłonięto szczegóły";
    }
    return "Zmieniono: "
        + e.changed().stream()
            .map(f -> label(f).toLowerCase(java.util.Locale.ROOT))
            .collect(Collectors.joining(", "));
  }

  private static String label(RevisionField field) {
    return switch (field) {
      case TITLE -> "Tytuł";
      case SUMMARY -> "Streszczenie";
      case SEVERITY -> "Ważność";
      case STATUS -> "Status";
      case PROJECT -> "Projekt";
      case AFFECTED -> "Dodatkowe podmioty";
      case CATEGORIES -> "Kategorie";
      case LEAKED_DATA -> "Rodzaj danych";
      case DETECTED_AT -> "Wykrycie";
      case OCCURRED_AT -> "Wystąpienie";
      case DESCRIPTION -> "Opis";
      case IMPACT -> "Wpływ";
      case ROOT_CAUSE -> "Przyczyna źródłowa";
      case RECOMMENDATIONS -> "Rekomendacje";
      case VISIBILITY -> "Widoczność szczegółów";
    };
  }

  private String value(RevisionField field, IncidentSnapshot s) {
    String value =
        switch (field) {
          case TITLE -> s.title();
          case SUMMARY -> s.summary();
          case SEVERITY -> Chip.of(s.severity()).label();
          case STATUS -> Chip.of(s.status()).label();
          case PROJECT -> s.project() == null ? null : s.project().name();
          case AFFECTED -> names(s.affected());
          case CATEGORIES -> names(s.categories());
          case LEAKED_DATA ->
              s.leakedData().stream().map(LeakedData::label).collect(Collectors.joining(", "))
                  + (s.leakedDataNote() == null ? "" : " (" + s.leakedDataNote() + ")");
          case DETECTED_AT -> views.display(s.detectedAt(), s.detectedDateOnly());
          case OCCURRED_AT -> views.display(s.occurredAt(), s.occurredDateOnly());
          case DESCRIPTION -> s.description();
          case IMPACT -> s.impact();
          case ROOT_CAUSE -> s.rootCause();
          case RECOMMENDATIONS -> s.recommendations();
          case VISIBILITY -> s.detailsHidden() ? "Tylko zespół" : "Publiczne";
        };
    return value == null ? "" : value;
  }

  private static String names(List<Named> items) {
    return items.stream().map(Named::name).collect(Collectors.joining(", "));
  }
}
