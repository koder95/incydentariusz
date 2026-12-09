package pl.koder95.incydentariusz.web;

import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import pl.koder95.incydentariusz.taxonomy.CategoryService;
import pl.koder95.incydentariusz.web.mock.MockData;
import pl.koder95.incydentariusz.web.view.ViewMapper;
import pl.koder95.incydentariusz.web.view.Views.Option;
import pl.koder95.incydentariusz.web.view.Views.Tab;

/** Logowanie, rejestracja, kategorie oraz ustawienia konta: subskrypcje i powiadomienia. */
@Controller
class AccountController {

  private final MockData data;
  private final CategoryService categories;
  private final ViewMapper views;

  AccountController(MockData data, CategoryService categories, ViewMapper views) {
    this.data = data;
    this.categories = categories;
    this.views = views;
  }

  @GetMapping("/login")
  String login(
      @RequestParam(required = false) String error,
      @RequestParam(required = false) String logout,
      Model model) {
    model.addAttribute("pageTitle", "Logowanie");
    model.addAttribute("loginError", error != null);
    model.addAttribute("loggedOut", logout != null);
    return "auth/login";
  }

  @GetMapping("/register")
  String register(Model model) {
    model.addAttribute("pageTitle", "Załóż konto");
    return "auth/register";
  }

  @GetMapping("/taxonomy")
  String taxonomy(Model model) {
    model.addAttribute("pageTitle", "Kategorie incydentów");
    model.addAttribute("categories", views.categories(categories.tree()));
    return "taxonomy";
  }

  @GetMapping("/account/subscriptions")
  String subscriptions(Model model) {
    model.addAttribute("pageTitle", "Subskrypcje");
    model.addAttribute("subscriptions", data.subscriptions());
    model.addAttribute(
        "channels",
        List.of(
            new Option("IN_APP", "Tylko w aplikacji", false),
            new Option("EMAIL_INSTANT", "E-mail natychmiast", true),
            new Option("EMAIL_DIGEST", "Dzienny digest e-mail", false)));
    tabs(model, true);
    return "account/subscriptions";
  }

  @GetMapping("/account/notifications")
  String notifications(Model model) {
    model.addAttribute("pageTitle", "Powiadomienia");
    model.addAttribute("notifications", data.notifications());
    tabs(model, false);
    return "account/notifications";
  }

  private void tabs(Model model, boolean subscriptions) {
    model.addAttribute(
        "tabs",
        List.of(
            new Tab(
                "Powiadomienia",
                "/account/notifications",
                !subscriptions,
                data.unreadNotificationCount()),
            new Tab(
                "Subskrypcje",
                "/account/subscriptions",
                subscriptions,
                data.subscriptions().size())));
  }
}
