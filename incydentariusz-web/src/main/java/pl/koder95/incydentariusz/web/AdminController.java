package pl.koder95.incydentariusz.web;

import java.util.List;
import java.util.Locale;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import pl.koder95.incydentariusz.incident.IncidentQuery;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.organization.ReservedSlugService;
import pl.koder95.incydentariusz.web.mock.MockData;
import pl.koder95.incydentariusz.web.view.ViewMapper;
import pl.koder95.incydentariusz.web.view.Views.ModerationItem;
import pl.koder95.incydentariusz.web.view.Views.ReservedSlug;
import pl.koder95.incydentariusz.web.view.Views.Tab;

/**
 * Panel administracyjny: moderacja szkiców i zastrzeżone slugi z bazy; użytkownicy i synchronizacja
 * korzystają jeszcze z danych przykładowych (kamienie milowe 4 i 8).
 */
@Controller
@RequestMapping("/admin")
class AdminController {

  private final IncidentService incidents;
  private final ReservedSlugService reservedSlugs;
  private final ViewMapper views;
  private final MockData data;

  AdminController(
      IncidentService incidents,
      ReservedSlugService reservedSlugs,
      ViewMapper views,
      MockData data) {
    this.incidents = incidents;
    this.reservedSlugs = reservedSlugs;
    this.views = views;
    this.data = data;
  }

  @GetMapping
  String moderation(Model model) {
    model.addAttribute("pageTitle", "Moderacja");
    model.addAttribute("queue", queue());
    model.addAttribute("users", data.users());
    tabs(model, "moderation");
    return "admin/moderation";
  }

  @GetMapping("/sync")
  String sync(Model model) {
    model.addAttribute("pageTitle", "Synchronizacja");
    model.addAttribute("sync", data.syncState());
    tabs(model, "sync");
    return "admin/sync";
  }

  @GetMapping("/reserved-slugs")
  String reservedSlugs(Model model) {
    model.addAttribute("pageTitle", "Zastrzeżone slugi");
    model.addAttribute("slugs", slugs());
    tabs(model, "slugs");
    return "admin/reserved-slugs";
  }

  private List<ModerationItem> queue() {
    return incidents
        .search(
            IncidentQuery.builder().includeDrafts(true).status(IncidentStatus.DRAFT).build(),
            PageRequest.of(0, IncidentController.PAGE_SIZE))
        .map(i ->
            new ModerationItem(
                i.getPublicId(),
                i.getTitle(),
                i.getAuthor() == null ? "—" : i.getAuthor().getDisplayName(),
                views.display(i.getCreatedAt())))
        .getContent();
  }

  private List<ReservedSlug> slugs() {
    return reservedSlugs.list().stream()
        .map(s ->
            new ReservedSlug(
                s.getSlug().toUpperCase(Locale.ROOT),
                s.getOwner() == null ? "Właściciel serwisu" : s.getOwner().getDisplayName(),
                s.getReason(),
                views.display(s.getCreatedAt())))
        .toList();
  }

  private void tabs(Model model, String active) {
    model.addAttribute(
        "tabs",
        List.of(
            new Tab("Moderacja", "/admin", "moderation".equals(active), queue().size()),
            new Tab("Synchronizacja", "/admin/sync", "sync".equals(active), null),
            new Tab(
                "Zastrzeżone slugi",
                "/admin/reserved-slugs",
                "slugs".equals(active),
                slugs().size())));
  }
}
