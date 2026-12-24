package pl.koder95.incydentariusz.web;

import jakarta.servlet.http.HttpServletResponse;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import pl.koder95.incydentariusz.access.AccessPolicy;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.federation.CentralIncidents;
import pl.koder95.incydentariusz.federation.CentralUnavailableException;
import pl.koder95.incydentariusz.federation.ForeignIncident;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.taxonomy.CategoryService;
import pl.koder95.incydentariusz.web.security.CurrentAccount;
import pl.koder95.incydentariusz.web.view.Chip;
import pl.koder95.incydentariusz.web.view.Pagers;
import pl.koder95.incydentariusz.web.view.ViewMapper;
import pl.koder95.incydentariusz.web.view.Views.CentralRow;
import pl.koder95.incydentariusz.web.view.Views.Crumb;
import pl.koder95.incydentariusz.web.view.Views.Option;
import pl.koder95.incydentariusz.web.view.Views.Tab;

/**
 * Incydenty innych instancji, pobierane z centrali w chwili wyświetlania (R-FED-6). Mają osobne
 * strony, więc lista własnych incydentów nigdy nie czeka na centralę.
 */
@Controller
@RequestMapping(CentralIncidentController.PATH)
class CentralIncidentController {

  static final String PATH = "/incidents/central";

  private final CentralIncidents central;
  private final CategoryService categories;
  private final AccessPolicy access;
  private final CurrentAccount account;
  private final ViewMapper views;

  CentralIncidentController(
      CentralIncidents central,
      CategoryService categories,
      AccessPolicy access,
      CurrentAccount account,
      ViewMapper views) {
    this.central = central;
    this.categories = categories;
    this.access = access;
    this.account = account;
    this.views = views;
  }

  /**
   * Zakładki „Ta instancja” i „Centrala” z zachowaniem filtrów wspólnych dla obu list; pusta lista
   * tam, gdzie nie ma połączenia z centralą.
   */
  static List<Tab> tabs(CentralIncidents central, boolean remote, Map<String, String> filters) {
    if (!central.isAvailable()) {
      return List.of();
    }
    Map<String, String> shared = new LinkedHashMap<>(filters);
    // Grupy i projekty wybiera się z listy tylko w tej instancji.
    shared.remove("group");
    shared.remove("project");
    return List.of(
        new Tab("Ta instancja", Pagers.link("/incidents", shared), !remote, null),
        new Tab("Inne instancje", Pagers.link(PATH, shared), remote, null));
  }

  @GetMapping
  String list(
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "") String severity,
      @RequestParam(defaultValue = "") String status,
      @RequestParam(defaultValue = "") String org,
      @RequestParam(defaultValue = "") String category,
      @RequestParam(defaultValue = "") String from,
      @RequestParam(defaultValue = "") String to,
      @RequestParam(defaultValue = "") String ioc,
      @RequestParam(defaultValue = "0") int page,
      Model model) {
    requireCentral();
    Map<String, String> filters = new LinkedHashMap<>();
    filters.put("q", q);
    filters.put("severity", severity);
    filters.put("status", status);
    filters.put("org", org);
    filters.put("category", category);
    filters.put("from", from);
    filters.put("to", to);
    filters.put("ioc", ioc);
    model.addAllAttributes(filters);
    model.addAttribute("pageTitle", "Incydenty innych instancji");
    model.addAttribute("tabs", tabs(central, true, filters));
    model.addAttribute("filtered", filters.values().stream().anyMatch(v -> !v.isBlank()));
    model.addAttribute(
        "severities",
        Arrays.stream(Severity.values())
            .map(s -> new Option(s.name(), Chip.of(s).label(), s.name().equals(severity)))
            .toList());
    model.addAttribute(
        "statuses",
        Arrays.stream(IncidentStatus.values())
            .filter(IncidentStatus::isPublic)
            .map(s -> new Option(s.name(), Chip.of(s).label(), s.name().equals(status)))
            .toList());
    model.addAttribute(
        "categoryOptions", IncidentController.categoryOptions(categories.tree(), "", category));
    model.addAttribute("invalid", null);
    model.addAttribute("unavailable", false);
    model.addAttribute("reason", null);
    model.addAttribute("count", null);
    model.addAttribute("incidents", List.of());
    model.addAttribute("pager", null);
    boolean admin = access.isAdmin(account.get());
    try {
      ForeignIncident.Page found = central.search(filters, Pagers.number(page));
      model.addAttribute("count", Long.toString(found.totalItems()));
      model.addAttribute("incidents", found.items().stream().map(r -> row(r, admin)).toList());
      int total = (int) Math.ceilDiv(found.totalItems(), Math.max(1, found.size()));
      model.addAttribute("pager", Pagers.of(found.page(), total, PATH, filters));
    } catch (RuleViolationException e) {
      model.addAttribute("invalid", e.getMessage());
    } catch (CentralUnavailableException e) {
      unavailable(model, e);
    }
    return "central/list";
  }

  @GetMapping("/{id}")
  String detail(@PathVariable String id, Model model, HttpServletResponse response) {
    requireCentral();
    IncidentId incident =
        IncidentId.tryParse(id).orElseThrow(() -> new NotFoundException("Incydent " + id));
    model.addAttribute("pageTitle", incident.format());
    model.addAttribute(
        "breadcrumbs",
        List.of(new Crumb("Inne instancje", PATH), new Crumb(incident.format(), null)));
    model.addAttribute("unavailable", false);
    model.addAttribute("reason", null);
    model.addAttribute("source", null);
    model.addAttribute("i", null);
    try {
      ForeignIncident found =
          central.find(incident).orElseThrow(() -> new NotFoundException("Incydent " + id));
      model.addAttribute("pageTitle", found.content().title());
      model.addAttribute("i", views.central(found, central.url(incident.format())));
      if (access.isAdmin(account.get())) {
        model.addAttribute("source", source(found.source()));
      }
    } catch (CentralUnavailableException e) {
      response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
      unavailable(model, e);
    }
    return "central/detail";
  }

  /** Przyczynę (np. odrzucony token) widzi tylko administracja. */
  private void unavailable(Model model, CentralUnavailableException e) {
    model.addAttribute("unavailable", true);
    model.addAttribute("reason", access.isAdmin(account.get()) ? e.getMessage() : null);
  }

  private CentralRow row(ForeignIncident.Row r, boolean admin) {
    return new CentralRow(
        r.id(),
        r.title(),
        Chip.of(r.severity()),
        Chip.of(r.status()),
        r.organizationName(),
        r.groupName(),
        views.display(r.detectedAt(), Boolean.TRUE.equals(r.detectedDateOnly())),
        admin ? source(r.source()) : null);
  }

  private static String source(String informant) {
    return informant == null ? "prowadzi centrala" : "przez informatora " + informant;
  }

  private void requireCentral() {
    if (!central.isAvailable()) {
      throw new NotFoundException("Połączenie z centralą");
    }
  }
}
