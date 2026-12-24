package pl.koder95.incydentariusz.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pl.koder95.incydentariusz.common.LegalProperties;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.taxonomy.CategoryService;
import pl.koder95.incydentariusz.user.PasswordRules;
import pl.koder95.incydentariusz.user.RegistrationService;
import pl.koder95.incydentariusz.web.security.AbuseProtection;
import pl.koder95.incydentariusz.web.security.SecondFactor;
import pl.koder95.incydentariusz.web.view.ViewMapper;

/** Logowanie, rejestracja, kategorie oraz ustawienia konta: subskrypcje i powiadomienia. */
@Controller
class AccountController {

  private final CategoryService categories;
  private final ViewMapper views;
  private final RegistrationService registration;
  private final AbuseProtection protection;
  private final LegalProperties legal;

  AccountController(
      CategoryService categories,
      ViewMapper views,
      RegistrationService registration,
      AbuseProtection protection,
      LegalProperties legal) {
    this.categories = categories;
    this.views = views;
    this.registration = registration;
    this.protection = protection;
    this.legal = legal;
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
    if (SecondFactor.awaitsCode(auth)) {
      return "redirect:/login/code";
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
    form(model);
    return "auth/register";
  }

  @PostMapping("/register")
  String register(
      @RequestParam(defaultValue = "") String displayName,
      @RequestParam(defaultValue = "") String email,
      @RequestParam(defaultValue = "") String password,
      @RequestParam(defaultValue = "false") boolean terms,
      HttpServletRequest request,
      Model model) {
    try {
      if (!protection.tryRegister(request)) {
        throw new RuleViolationException(
            "Za dużo rejestracji z tego adresu. Spróbuj ponownie za godzinę.");
      }
      registration.register(email, displayName, password, terms);
      return "redirect:/register?sent=1";
    } catch (RuleViolationException e) {
      model.addAttribute("pageTitle", "Załóż konto");
      model.addAttribute("sent", false);
      model.addAttribute("registerError", e.getMessage());
      model.addAttribute("displayName", displayName);
      model.addAttribute("email", email);
      form(model);
      return "auth/register";
    }
  }

  private void form(Model model) {
    model.addAttribute("passwordHint", PasswordRules.DESCRIPTION);
    model.addAttribute("closed", legal.allowsRegistration() ? null : RegistrationService.CLOSED);
    model.addAttribute("minimumAge", LegalProperties.MINIMUM_AGE);
    model.addAttribute("operator", legal.operator());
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
}
