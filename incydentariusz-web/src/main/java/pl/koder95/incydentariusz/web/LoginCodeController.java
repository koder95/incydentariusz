package pl.koder95.incydentariusz.web;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;
import pl.koder95.incydentariusz.user.TotpService;
import pl.koder95.incydentariusz.web.security.AbuseProtection;
import pl.koder95.incydentariusz.web.security.CodeLogin;
import pl.koder95.incydentariusz.web.security.SecondFactor;

/** Drugi krok logowania kont z weryfikacją kodem (R-AUTH-12). */
@Controller
class LoginCodeController {

  private final AppUserRepository users;
  private final TotpService totp;
  private final AbuseProtection protection;
  private final CodeLogin login;

  LoginCodeController(
      AppUserRepository users, TotpService totp, AbuseProtection protection, CodeLogin login) {
    this.users = users;
    this.totp = totp;
    this.protection = protection;
    this.login = login;
  }

  @GetMapping("/login/code")
  String code(Authentication auth, Model model) {
    return SecondFactor.awaitsCode(auth) ? form(auth, null, model) : "redirect:/";
  }

  @PostMapping("/login/code")
  String verify(
      @RequestParam(defaultValue = "") String code,
      Authentication auth,
      HttpServletRequest request,
      HttpServletResponse response,
      Model model)
      throws ServletException, IOException {
    if (!SecondFactor.awaitsCode(auth)) {
      return "redirect:/";
    }
    AppUser user = users.findByEmail(auth.getName()).orElse(null);
    if (user == null || !totp.isEnabled(user)) {
      // Weryfikację wyłączono w trakcie logowania: wystarczy zalogować się od nowa.
      login.cancel(request, response, auth);
      return "redirect:/login";
    }
    if (!protection.tryCode(user.getEmail())) {
      return form(auth, AbuseProtection.CODES_BLOCKED, model);
    }
    if (!totp.verify(user, code)) {
      return form(auth, "Kod nie pasuje albo był już użyty. Wpisz bieżący kod.", model);
    }
    protection.codeAccepted(user.getEmail());
    login.complete(request, response, auth);
    return null;
  }

  private static String form(Authentication auth, String error, Model model) {
    model.addAttribute("pageTitle", "Podaj kod");
    model.addAttribute("accountEmail", auth.getName());
    model.addAttribute("codeError", error);
    return "auth/code";
  }
}
