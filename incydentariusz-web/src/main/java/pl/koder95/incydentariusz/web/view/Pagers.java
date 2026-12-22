package pl.koder95.incydentariusz.web.view;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.web.util.UriComponentsBuilder;
import pl.koder95.incydentariusz.web.view.Views.Pager;

/** Odnośniki do sąsiednich stron listy, z zachowaniem filtrów. */
public final class Pagers {

  /** Najwyższy numer strony przyjmowany z adresu. */
  private static final int MAX_PAGE = 100_000;

  private Pagers() {}

  /** Numer strony z adresu sprowadzony do dozwolonego zakresu. */
  public static int number(int requested) {
    return Math.clamp(requested, 0, MAX_PAGE);
  }

  /**
   * Buduje odnośniki.
   *
   * @param page bieżąca strona
   * @param path ścieżka listy
   * @param filters parametry filtrów; puste są pomijane
   * @return odnośniki albo {@code null}, gdy wszystko mieści się na jednej stronie
   */
  public static Pager of(Page<?> page, String path, Map<String, String> filters) {
    if (page.getTotalPages() <= 1) {
      return null;
    }
    return new Pager(
        page.hasPrevious() ? url(path, filters, page.getNumber() - 1) : null,
        page.hasNext() ? url(path, filters, page.getNumber() + 1) : null,
        "Strona " + (page.getNumber() + 1) + " z " + page.getTotalPages());
  }

  /** Adres z niepustymi parametrami filtrów. */
  public static String link(String path, Map<String, String> filters) {
    return url(path, filters, 0);
  }

  private static String url(String path, Map<String, String> filters, int page) {
    UriComponentsBuilder url = UriComponentsBuilder.fromPath(path);
    // Wartości jako zmienne szablonu, żeby znaki &, + i {} z filtrów były zakodowane.
    Map<String, Object> values = new LinkedHashMap<>();
    filters.forEach((name, value) -> {
      if (value != null && !value.isBlank()) {
        url.queryParam(name, "{" + name + "}");
        values.put(name, value);
      }
    });
    if (page > 0) {
      url.queryParam("page", page);
    }
    return url.encode().buildAndExpand(values).toUriString();
  }
}
