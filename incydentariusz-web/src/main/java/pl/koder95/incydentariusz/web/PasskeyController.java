package pl.koder95.incydentariusz.web;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import pl.koder95.incydentariusz.web.security.Passkeys;
import pl.koder95.incydentariusz.web.security.SecondFactor;

/**
 * Drugi krok logowania właściciela serwisu: potwierdzenie kluczem dostępu, a przy pierwszym
 * logowaniu jego dodanie.
 */
@Controller
class PasskeyController {

  private final Passkeys passkeys;

  PasskeyController(Passkeys passkeys) {
    this.passkeys = passkeys;
  }

  @GetMapping("/login/passkey")
  String passkey(Authentication auth, Model model) {
    if (!SecondFactor.awaitsPasskey(auth)) {
      return "redirect:/";
    }
    boolean registered = passkeys.count(auth.getName()) > 0;
    model.addAttribute("pageTitle", registered ? "Potwierdź logowanie" : "Dodaj klucz dostępu");
    model.addAttribute("registered", registered);
    model.addAttribute("accountEmail", auth.getName());
    return "auth/passkey";
  }
}
