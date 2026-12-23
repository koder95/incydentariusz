package pl.koder95.incydentariusz.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pl.koder95.incydentariusz.access.AccessPolicy;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.taxonomy.CategoryService;
import pl.koder95.incydentariusz.taxonomy.CategoryService.CategoryDetails;
import pl.koder95.incydentariusz.taxonomy.CategoryService.CategoryNode;
import pl.koder95.incydentariusz.web.security.CurrentAccount;
import pl.koder95.incydentariusz.web.view.Views.Option;

/** Edycja słownika kategorii (R-INC-14); tylko administrator. */
@Controller
@RequestMapping(CategoryController.PATH)
class CategoryController {

  static final String PATH = "/admin/categories";

  private final CategoryService categories;
  private final AccessPolicy access;
  private final CurrentAccount account;

  CategoryController(CategoryService categories, AccessPolicy access, CurrentAccount account) {
    this.categories = categories;
    this.access = access;
    this.account = account;
  }

  /**
   * Kategoria w panelu.
   *
   * @param used liczba incydentów
   * @param canDelete czy nic jej nie używa
   * @param parents możliwe kategorie nadrzędne z zaznaczoną bieżącą; puste, gdy sama ma
   *     podkategorie
   */
  record Row(
      String slug,
      String name,
      String description,
      boolean dataLeak,
      String used,
      boolean canDelete,
      List<Option> parents,
      List<Row> children) {}

  @GetMapping
  String list(Model model) {
    AccessPolicy.require(access.canEditCategories(account.get()));
    List<CategoryNode> tree = categories.tree();
    Map<String, Long> usage = categories.usage();
    List<Row> rows = new ArrayList<>();
    for (CategoryNode root : tree) {
      rows.add(
          row(
              root,
              null,
              tree,
              usage,
              root.children().stream()
                  .map(c -> row(c, root.slug(), tree, usage, List.of()))
                  .toList()));
    }
    model.addAttribute("pageTitle", "Edycja kategorii");
    model.addAttribute("rows", rows);
    model.addAttribute("roots", parents(tree, null, null));
    return "admin/categories";
  }

  private static Row row(
      CategoryNode n,
      String parent,
      List<CategoryNode> tree,
      Map<String, Long> usage,
      List<Row> children) {
    long used = usage.getOrDefault(n.slug(), 0L);
    return new Row(
        n.slug(),
        n.name(),
        n.description() == null ? "" : n.description(),
        n.dataLeak(),
        Long.toString(used),
        used == 0 && children.isEmpty(),
        children.isEmpty() ? parents(tree, n.slug(), parent) : List.of(),
        children);
  }

  private static List<Option> parents(List<CategoryNode> tree, String self, String selected) {
    return tree.stream()
        .filter(p -> !p.slug().equals(self))
        .map(p -> new Option(p.slug(), p.name(), p.slug().equals(selected)))
        .toList();
  }

  @PostMapping
  String create(
      @RequestParam String slug,
      @RequestParam String name,
      @RequestParam(required = false) String description,
      @RequestParam(required = false) String parent,
      @RequestParam(defaultValue = "false") boolean dataLeak,
      RedirectAttributes redirect) {
    return change(
        redirect,
        "Dodano kategorię.",
        () -> categories.create(slug, new CategoryDetails(name, description, parent, dataLeak)));
  }

  @PostMapping("/{slug}")
  String update(
      @PathVariable String slug,
      @RequestParam String name,
      @RequestParam(required = false) String description,
      @RequestParam(required = false) String parent,
      @RequestParam(defaultValue = "false") boolean dataLeak,
      RedirectAttributes redirect) {
    return change(
        redirect,
        "Zapisano kategorię.",
        () -> categories.update(slug, new CategoryDetails(name, description, parent, dataLeak)));
  }

  @PostMapping("/{slug}/delete")
  String delete(@PathVariable String slug, RedirectAttributes redirect) {
    return change(redirect, "Usunięto kategorię.", () -> categories.delete(slug));
  }

  private String change(RedirectAttributes redirect, String done, Runnable action) {
    AccessPolicy.require(access.canEditCategories(account.get()));
    try {
      action.run();
      redirect.addFlashAttribute("flash", done);
    } catch (RuleViolationException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return "redirect:" + PATH;
  }
}
