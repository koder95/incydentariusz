package pl.koder95.incydentariusz.taxonomy;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Odczyt słownika kategorii incydentów. */
@Service
@Transactional(readOnly = true)
public class CategoryService {

  private final CategoryRepository categories;

  CategoryService(CategoryRepository categories) {
    this.categories = categories;
  }

  /**
   * Drzewo kategorii: kategorie główne z podkategoriami, alfabetycznie.
   *
   * @return kategorie główne
   */
  public List<CategoryNode> tree() {
    List<Category> all = categories.findAllByOrderByNameAsc();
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

  private static CategoryNode node(Category category, List<CategoryNode> children) {
    return new CategoryNode(
        category.getSlug(), category.getName(), category.getDescription(), List.copyOf(children));
  }

  /**
   * Węzeł drzewa kategorii.
   *
   * @param slug slug kategorii
   * @param name nazwa
   * @param description opis
   * @param children podkategorie
   */
  public record CategoryNode(
      String slug, String name, String description, List<CategoryNode> children) {}
}
