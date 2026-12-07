package pl.koder95.incydentariusz.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import pl.koder95.incydentariusz.web.mock.MockData;

/** Dashboard: najnowsze incydenty, statystyki ważności, obserwowane dla zalogowanego. */
@Controller
class HomeController {

  private final MockData data;

  HomeController(MockData data) {
    this.data = data;
  }

  @GetMapping("/")
  String home(Model model) {
    model.addAttribute("pageTitle", "Rejestr incydentów");
    model.addAttribute("incidents", data.incidents().stream().limit(5).toList());
    model.addAttribute("stats", data.severityStats());
    model.addAttribute("totalIncidents", data.incidents().size());
    model.addAttribute("totalOrgs", data.orgs().size());
    model.addAttribute("totalInformants", data.informants().size());
    model.addAttribute("topCwes", data.cwes().stream().limit(4).toList());
    model.addAttribute("watched", data.notifications());
    return "index";
  }
}
