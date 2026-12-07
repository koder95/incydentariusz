package pl.koder95.incydentariusz.web;

import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import pl.koder95.incydentariusz.web.mock.MockData;
import pl.koder95.incydentariusz.web.view.Views.Tab;

/** Panel administracyjny: moderacja, użytkownicy, synchronizacja, zastrzeżone slugi. */
@Controller
@RequestMapping("/admin")
class AdminController {

  private final MockData data;

  AdminController(MockData data) {
    this.data = data;
  }

  @GetMapping
  String moderation(Model model) {
    model.addAttribute("pageTitle", "Moderacja");
    model.addAttribute("queue", data.moderationQueue());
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
    model.addAttribute("slugs", data.reservedSlugs());
    tabs(model, "slugs");
    return "admin/reserved-slugs";
  }

  private void tabs(Model model, String active) {
    model.addAttribute(
        "tabs",
        List.of(
            new Tab(
                "Moderacja", "/admin", "moderation".equals(active), data.moderationQueue().size()),
            new Tab("Synchronizacja", "/admin/sync", "sync".equals(active), null),
            new Tab(
                "Zastrzeżone slugi",
                "/admin/reserved-slugs",
                "slugs".equals(active),
                data.reservedSlugs().size())));
  }
}
