package pl.koder95.incydentariusz.taxonomy;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.common.Slugs;

/** Słownik kategorii incydentów: dwa poziomy, edytowane przez administratora (R-INC-14). */
@Service
@Transactional(readOnly = true)
public class CategoryService {

  private final CategoryRepository categories;
  private final JdbcClient jdbc;

  CategoryService(CategoryRepository categories, JdbcClient jdbc) {
    this.jdbc = jdbc;
    this.categories = categories;
  }

  /**
   * Drzewo kategorii: kategorie główne z podkategoriami, alfabetycznie.
   *
   * @return kategorie główne
   */
  public List<CategoryNode> tree() {
    List<Category> all = sorted(categories.findAll());
    Map<Long, List<CategoryNode>> children = new LinkedHashMap<>();
    for (Category category : all) {
      if (category.getParent() != null) {
        children
            .computeIfAbsent(category.getParent().getId(), id -> new ArrayList<>())
            .add(node(category, List.of()));
      }
    }
    return all.stream()
        .filter(c -> c.getParent() == null)
        .map(c -> node(c, children.getOrDefault(c.getId(), List.of())))
        .toList();
  }

  /** Liczba incydentów, także szkiców, według slugu kategorii; nieużywanych tu nie ma. */
  public Map<String, Long> usage() {
    Map<String, Long> usage = new HashMap<>();
    jdbc.sql(
            """
            select c.slug, count(*) from incident_category ic
            join category c on c.id = ic.category_id group by c.slug
            """)
        .query(rs -> {
          usage.put(rs.getString(1), rs.getLong(2));
        });
    return usage;
  }

  /**
   * Dodaje kategorię.
   *
   * @param slug stały identyfikator; po nim rozpoznają kategorię filtry, API i centrala
   * @throws RuleViolationException gdy slug jest zajęty albo dane są niepoprawne
   */
  @Transactional
  public Category create(String slug, CategoryDetails details) {
    String normalized = Slugs.requireHyphenated(slug);
    if (categories.findBySlug(normalized).isPresent()) {
      throw new RuleViolationException("Kategoria „" + normalized + "” już istnieje.");
    }
    Category category = new Category(normalized);
    describe(category, details);
    return categories.save(category);
  }

  /**
   * Zmienia kategorię; slug zostaje. Incydenty od razu pokazują nową nazwę, a ich historia zmian
   * zachowuje dawną.
   */
  @Transactional
  public Category update(String slug, CategoryDetails details) {
    Category category = get(slug);
    if (category.isDataLeak() && !details.dataLeak() && hasLeakedData(category)) {
      throw new RuleViolationException(
          "Przy incydentach z tą kategorią wskazano już rodzaj danych, więc musi dalej dotyczyć"
              + " wycieku.");
    }
    describe(category, details);
    return category;
  }

  /**
   * Usuwa kategorię, której nic nie używa.
   *
   * @throws RuleViolationException gdy ma podkategorie albo jest w jakimś incydencie
   */
  @Transactional
  public void delete(String slug) {
    Category category = get(slug);
    if (categories.existsByParent(category)) {
      throw new RuleViolationException("Najpierw usuń albo przenieś podkategorie.");
    }
    if (usage().containsKey(category.getSlug())) {
      throw new RuleViolationException(
          "Kategorii używają incydenty, więc nie można jej usunąć. Możesz zmienić jej nazwę.");
    }
    categories.delete(category);
  }

  private boolean hasLeakedData(Category category) {
    return jdbc.sql(
            """
            select exists (select 1 from incident_category ic join incident i on i.id = ic.incident_id
              where ic.category_id = :id and i.leaked_data <> '')
            """)
        .param("id", category.getId())
        .query(Boolean.class)
        .single();
  }

  private Category get(String slug) {
    return categories
        .findBySlug(slug)
        .orElseThrow(() -> new ResourceNotFoundException("Nie ma kategorii " + slug + "."));
  }

  private void describe(Category category, CategoryDetails details) {
    if (details.name() == null || details.name().length() > 100) {
      throw new RuleViolationException("Nazwa kategorii musi mieć od 1 do 100 znaków.");
    }
    if (details.description() != null && details.description().length() > 500) {
      throw new RuleViolationException("Opis kategorii może mieć do 500 znaków.");
    }
    Category parent = details.parentSlug() == null ? null : get(details.parentSlug());
    if (parent != null) {
      if (parent.getSlug().equals(category.getSlug())) {
        throw new RuleViolationException("Kategoria nie może być własną podkategorią.");
      }
      if (parent.getParent() != null
          || category.getId() != null && categories.existsByParent(category)) {
        throw new RuleViolationException("Kategorie mają tylko dwa poziomy.");
      }
    }
    category.describe(details.name(), details.description(), parent, details.dataLeak());
  }

  /**
   * Dane kategorii bez slugu.
   *
   * @param parentSlug kategoria nadrzędna albo {@code null} dla głównej
   * @param dataLeak czy przy tej kategorii wskazuje się rodzaj danych
   */
  public record CategoryDetails(
      String name, String description, String parentSlug, boolean dataLeak) {
    public CategoryDetails {
      name = blankToNull(name);
      description = blankToNull(description);
      parentSlug = Slugs.normalize(parentSlug);
    }

    private static String blankToNull(String text) {
      return text == null || text.isBlank() ? null : text.strip();
    }
  }

  /** Kolejność polskiego alfabetu, niezależna od ustawień bazy. */
  private static List<Category> sorted(List<Category> all) {
    Collator polish = Collator.getInstance(Locale.of("pl"));
    return all.stream().sorted(Comparator.comparing(Category::getName, polish)).toList();
  }

  private static CategoryNode node(Category category, List<CategoryNode> children) {
    return new CategoryNode(
        category.getSlug(),
        category.getName(),
        category.getDescription(),
        category.isDataLeak(),
        List.copyOf(children));
  }

  /**
   * Węzeł drzewa kategorii.
   *
   * @param slug slug kategorii
   * @param name nazwa
   * @param description opis
   * @param dataLeak czy przy kategorii wskazuje się rodzaj danych
   * @param children podkategorie
   */
  public record CategoryNode(
      String slug,
      String name,
      String description,
      boolean dataLeak,
      List<CategoryNode> children) {}
}
