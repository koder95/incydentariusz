package pl.koder95.incydentariusz.web;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Optional;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.PasswordResetService;
import pl.koder95.incydentariusz.user.PasswordRules;
import pl.koder95.incydentariusz.web.security.AbuseProtection;

/** Odzyskiwanie hasła linkiem z e-maila (R-AUTH-11). */
@Controller
class PasswordController {

  private final PasswordResetService resets;
  private final AbuseProtection protection;

  PasswordController(PasswordResetService resets, AbuseProtection protection) {
    this.resets = resets;
    this.protection = protection;
  }

  @GetMapping("/password/forgot")
  String forgot(@RequestParam(required = false) String sent, Model model) {
    model.addAttribute("pageTitle", sent == null ? "Odzyskaj hasło" : "Sprawdź skrzynkę");
    model.addAttribute("sent", sent != null);
    return "auth/forgot";
  }

  /** Odpowiedź jest zawsze taka sama, więc nie zdradza, czy konto istnieje. */
  @PostMapping("/password/forgot")
  String forgot(
      @RequestParam(defaultValue = "") String email,
      HttpServletRequest request,
      RedirectAttributes redirect) {
    if (!protection.tryPasswordReset(request)) {
      redirect.addFlashAttribute(
          "flashError", "Za dużo próśb o hasło z tego adresu. Spróbuj ponownie za godzinę.");
      return "redirect:/password/forgot";
    }
    resets.request(email);
    return "redirect:/password/forgot?sent=1";
  }

  @GetMapping("/password/reset")
  String reset(
      @RequestParam(defaultValue = "") String token, Model model, RedirectAttributes redirect) {
    return resets.isValid(token) ? form(token, null, model) : expired(redirect);
  }

  @PostMapping("/password/reset")
  String reset(
      @RequestParam(defaultValue = "") String token,
      @RequestParam(defaultValue = "") String password,
      Model model,
      RedirectAttributes redirect) {
    Optional<AppUser> account;
    try {
      account = resets.reset(token, password);
    } catch (RuleViolationException e) {
      return form(token, e.getMessage(), model);
    }
    if (account.isEmpty()) {
      return expired(redirect);
    }
    protection.passwordChanged(account.get().getEmail());
    redirect.addFlashAttribute("flash", "Ustawiono nowe hasło. Możesz się zalogować.");
    return "redirect:/login";
  }

  private static String form(String token, String error, Model model) {
    model.addAttribute("pageTitle", "Ustaw nowe hasło");
    model.addAttribute("resetToken", token);
    model.addAttribute("resetError", error);
    model.addAttribute("passwordHint", PasswordRules.DESCRIPTION);
    return "auth/reset";
  }

  private static String expired(RedirectAttributes redirect) {
    redirect.addFlashAttribute(
        "flashError", "Link jest nieważny, wygasł albo był już użyty. Poproś o nowy.");
    return "redirect:/password/forgot";
  }
}
