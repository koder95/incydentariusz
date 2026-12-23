package pl.koder95.incydentariusz.web.api;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import pl.koder95.incydentariusz.incident.DetailsScope;
import pl.koder95.incydentariusz.incident.IncidentQuery;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.web.view.Pagers;
import pl.koder95.incydentariusz.web.view.ViewMapper;

/**
 * Filtry listy incydentów wspólne dla API i kanału Atom, o tych samych nazwach co na stronie {@code
 * /incidents}. Niepoprawna wartość jest błędem, a nie jest pomijana jak na stronie: program nie
 * zauważyłby, że dostał niefiltrowaną listę.
 */
public record PublicFilters(
    String q,
    String severity,
    String status,
    String org,
    String group,
    String project,
    String category,
    String from,
    String to,
    String ioc) {

  /** Zapytanie w zakresie gościa: bez szkiców i bez dopasowań w ukrytych szczegółach. */
  IncidentQuery query(ViewMapper views) {
    return builder(views).build();
  }

  /**
   * Jak {@link #query}, do uzupełnienia o własne ograniczenia.
   *
   * @throws InvalidFilterException gdy filtr jest niepoprawny
   */
  public IncidentQuery.Builder builder(ViewMapper views) {
    // Slug grupy i projektu jest jednoznaczny tylko w organizacji.
    if (blank(org) == null && (blank(group) != null || blank(project) != null)) {
      throw new InvalidFilterException("Filtry group i project wymagają filtra org.");
    }
    LocalDate first = date("from", from);
    LocalDate last = date("to", to);
    return IncidentQuery.builder()
        .text(q)
        .severity(value("severity", severity, Severity.values()))
        .status(
            value(
                "status",
                status,
                Arrays.stream(IncidentStatus.values())
                    .filter(IncidentStatus::isPublic)
                    .toArray(IncidentStatus[]::new)))
        .organization(blank(org))
        .group(blank(group))
        .project(blank(project))
        .category(blank(category))
        .detectedBetween(
            first == null ? null : views.instant(first.atStartOfDay()),
            last == null ? null : views.instant(last.plusDays(1).atStartOfDay()))
        .ioc(ioc, DetailsScope.PUBLIC);
  }

  /**
   * Adres z tymi filtrami. Kanał z filtrami to dla czytnika osobny kanał, więc musi mieć własny.
   */
  String url(String path) {
    Map<String, String> values = new LinkedHashMap<>();
    values.put("q", q);
    values.put("severity", severity);
    values.put("status", status);
    values.put("org", org);
    values.put("group", group);
    values.put("project", project);
    values.put("category", category);
    values.put("from", from);
    values.put("to", to);
    values.put("ioc", ioc);
    return Pagers.link(path, values);
  }

  private static String blank(String text) {
    return text == null || text.isBlank() ? null : text.strip();
  }

  private static <E extends Enum<E>> E value(String name, String text, E[] allowed) {
    String wanted = blank(text);
    if (wanted == null) {
      return null;
    }
    return Arrays.stream(allowed)
        .filter(v -> v.name().equals(wanted))
        .findFirst()
        .orElseThrow(() ->
            new InvalidFilterException(
                "Filtr "
                    + name
                    + " przyjmuje: "
                    + Arrays.stream(allowed).map(Enum::name).collect(Collectors.joining(", "))
                    + "."));
  }

  private static LocalDate date(String name, String text) {
    String wanted = blank(text);
    if (wanted == null) {
      return null;
    }
    try {
      LocalDate date = LocalDate.parse(wanted);
      if (date.getYear() >= 1 && date.getYear() <= 9998) {
        return date;
      }
    } catch (DateTimeException e) {
      // Zgłaszany niżej razem z datą spoza zakresu.
    }
    throw new InvalidFilterException("Filtr " + name + " przyjmuje datę w postaci RRRR-MM-DD.");
  }
}
