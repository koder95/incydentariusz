package pl.koder95.incydentariusz.web;

import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import pl.koder95.incydentariusz.web.mock.MockData;
import pl.koder95.incydentariusz.web.view.Views.Crumb;
import pl.koder95.incydentariusz.web.view.Views.Informant;

/** Publiczna lista informatorów centralnego rejestru. */
@Controller
class InformantController {

  private final MockData data;

  InformantController(MockData data) {
    this.data = data;
  }

  @GetMapping("/informants")
  String list(Model model) {
    model.addAttribute("pageTitle", "Informatorzy");
    model.addAttribute("informants", data.informants());
    return "informants/list";
  }

  @GetMapping("/informants/{code}")
  String detail(@PathVariable String code, Model model) {
    Informant informant = data.informant(code).orElseThrow(() -> new NotFoundException(code));
    model.addAttribute("pageTitle", informant.code());
    model.addAttribute("informant", informant);
    model.addAttribute("incidents", data.incidentsFrom(informant.code()));
    model.addAttribute(
        "breadcrumbs",
        List.of(new Crumb("Informatorzy", "/informants"), new Crumb(informant.code(), null)));
    return "informants/detail";
  }
}
