package pl.koder95.incydentariusz.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** Strona główna. Na tym etapie tylko szkielet layoutu; dashboard powstanie w Etapie 2. */
@Controller
class HomeController {

  @GetMapping("/")
  String home(Model model) {
    model.addAttribute("pageTitle", "Incydentariusz");
    return "index";
  }
}
