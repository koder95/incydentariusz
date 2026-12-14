package pl.koder95.incydentariusz.web;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.taxonomy.CategoryService;
import pl.koder95.incydentariusz.user.PasswordRules;
import pl.koder95.incydentariusz.user.RegistrationService;
import pl.koder95.incydentariusz.web.mock.MockData;
import pl.koder95.incydentariusz.web.security.AbuseProtection;
import pl.koder95.incydentariusz.web.security.SecondFactor;
import pl.koder95.incydentariusz.web.view.ViewMapper;
import pl.koder95.incydentariusz.web.view.Views.Option;
import pl.koder95.incydentariusz.web.view.Views.Tab;

/** Logowanie, rejestracja, kategorie oraz ustawienia konta: subskrypcje i powiadomienia. */
@Controller
class AccountController {

  private final MockData data;
  private final CategoryService categories;
  private final ViewMapper views;
  private final RegistrationService registration;
  private final AbuseProtection protection;

  AccountController(
      MockData data,
      CategoryService categories,
      ViewMapper views,
      RegistrationService registration,
      AbuseProtection protection) {
    this.data = data;
    this.categories = categories;
    this.views = views;
    this.registration = registration;
    this.protection = protection;
  }

  @GetMapping("/login")
  String login(
      @RequestParam(required = false) String error,
      @RequestParam(required = false) String logout,
      @RequestParam(required = false) String blocked,
      @RequestParam(required = false) String unconfirmed,
      @RequestParam(required = false) String confirmed,
      Authentication auth,
      Model model) {
    if (SecondFactor.awaitsPasskey(auth)) {
      return "redirect:/login/passkey";
    }
    model.addAttribute("pageTitle", "Logowanie");
    model.addAttribute("loginError", error != null);
    model.addAttribute("loggedOut", logout != null);
    model.addAttribute("blocked", blocked != null);
    model.addAttribute("unconfirmed", unconfirmed != null);
    model.addAttribute("confirmed", confirmed != null);
    return "auth/login";
  }

  @GetMapping("/register")
  String register(@RequestParam(required = false) String sent, Model model) {
    model.addAttribute("pageTitle", sent == null ? "Załóż konto" : "Sprawdź skrzynkę");
    model.addAttribute("sent", sent != null);
    model.addAttribute("registerError", null);
    model.addAttribute("displayName", "");
    model.addAttribute("email", "");
    model.addAttribute("passwordHint", PasswordRules.DESCRIPTION);
    return "auth/register";
  }

  @PostMapping("/register")
  String register(
      @RequestParam(defaultValue = "") String displayName,
      @RequestParam(defaultValue = "") String email,
      @RequestParam(defaultValue = "") String password,
      HttpServletRequest request,
      Model model) {
    try {
      if (!protection.tryRegister(request)) {
        throw new RuleViolationException(
            "Za dużo rejestracji z tego adresu. Spróbuj ponownie za godzinę.");
      }
      registration.register(email, displayName, password);
      return "redirect:/register?sent=1";
    } catch (RuleViolationException e) {
      model.addAttribute("pageTitle", "Załóż konto");
      model.addAttribute("sent", false);
      model.addAttribute("registerError", e.getMessage());
      model.addAttribute("displayName", displayName);
      model.addAttribute("email", email);
      model.addAttribute("passwordHint", PasswordRules.DESCRIPTION);
      return "auth/register";
    }
  }

  @GetMapping("/register/confirm")
  String confirm(@RequestParam(defaultValue = "") String token, RedirectAttributes redirect) {
    if (registration.confirm(token).isPresent()) {
      return "redirect:/login?confirmed";
    }
    redirect.addFlashAttribute(
        "flashError", "Link potwierdzający jest nieważny albo wygasł. Zarejestruj się ponownie.");
    return "redirect:/register";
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
