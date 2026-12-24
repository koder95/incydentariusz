package pl.koder95.incydentariusz.web;

import jakarta.servlet.http.HttpSession;
import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pl.koder95.incydentariusz.common.DomainException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.user.AccountService;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.PasswordResetService;
import pl.koder95.incydentariusz.user.TotpService;
import pl.koder95.incydentariusz.web.security.AbuseProtection;
import pl.koder95.incydentariusz.web.security.CurrentAccount;
import pl.koder95.incydentariusz.web.security.Passkeys;
import pl.koder95.incydentariusz.web.view.QrCode;

/** Bezpieczeństwo konta: hasło i weryfikacja kodem z aplikacji (R-AUTH-11, R-AUTH-12). */
@Controller
@RequestMapping(AccountTabs.SECURITY)
class AccountSecurityController {

  /** Sekret, którego osoba jeszcze nie potwierdziła kodem. Nie trafia do bazy. */
  private static final String PENDING_SECRET = "account.totp.secret";

  private static final String REDIRECT = "redirect:" + AccountTabs.SECURITY;

  private final CurrentAccount account;
  private final AccountService accounts;
  private final PasswordResetService resets;
  private final TotpService totp;
  private final AbuseProtection protection;
  private final AccountTabs tabs;
  private final Passkeys passkeys;

  AccountSecurityController(
      CurrentAccount account,
      AccountService accounts,
      PasswordResetService resets,
      TotpService totp,
      AbuseProtection protection,
      AccountTabs tabs,
      Passkeys passkeys) {
    this.account = account;
    this.accounts = accounts;
    this.resets = resets;
    this.totp = totp;
    this.protection = protection;
    this.tabs = tabs;
    this.passkeys = passkeys;
  }

  @GetMapping
  String overview(Model model) {
    AppUser user = account.get();
    model.addAttribute("pageTitle", "Bezpieczeństwo konta");
    model.addAttribute("accountEmail", user.getEmail());
    model.addAttribute("usesPasskey", user.isServiceOwner());
    List<Passkeys.Entry> keys = user.isServiceOwner() ? passkeys.of(user.getEmail()) : List.of();
    model.addAttribute("passkeys", keys);
    model.addAttribute("canRemovePasskey", keys.size() > 1);
    model.addAttribute("codesAvailable", totp.isAvailable());
    model.addAttribute("codesEnabled", totp.isEnabled(user));
    model.addAttribute("recoveryLeft", totp.remainingRecoveryCodes(user));
    if (!model.containsAttribute("recoveryCodes")) {
      model.addAttribute("recoveryCodes", List.of());
    }
    tabs.add(user, model, AccountTabs.SECURITY);
    return "account/security";
  }

  /** Wysyła link do zmiany hasła na adres konta. */
  @PostMapping("/password")
  String password(RedirectAttributes redirect) {
    AppUser user = account.get();
    resets.request(user.getEmail());
    redirect.addFlashAttribute(
        "flash",
        "Link do zmiany hasła jest w drodze na "
            + user.getEmail()
            + ". Wysyłamy go najwyżej raz na 5 minut.");
    return REDIRECT;
  }

  /** Zaczyna włączanie kodów. Hasło chroni przed kimś, kto zastał otwartą sesję. */
  @PostMapping("/codes")
  String start(
      @RequestParam(defaultValue = "") String password,
      HttpSession session,
      RedirectAttributes redirect) {
    AppUser user = account.get();
    if (user.isServiceOwner() || totp.isEnabled(user) || !totp.isAvailable()) {
      return REDIRECT;
    }
    try {
      limited(user);
      if (!accounts.isPassword(user, password)) {
        throw new RuleViolationException("Nieprawidłowe hasło.");
      }
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
      return REDIRECT;
    }
    protection.codeAccepted(user.getEmail());
    session.setAttribute(PENDING_SECRET, totp.newSecret());
    return REDIRECT + "/codes";
  }

  @GetMapping("/codes")
  String setup(HttpSession session, Model model) {
    AppUser user = account.get();
    String secret = (String) session.getAttribute(PENDING_SECRET);
    if (secret == null) {
      return REDIRECT;
    }
    model.addAttribute("pageTitle", "Włącz weryfikację kodem");
    model.addAttribute("qr", QrCode.dataUri(totp.provisioningUri(user, secret)));
    model.addAttribute("secret", secret.replaceAll("(.{4})(?!$)", "$1 "));
    return "account/codes";
  }

  @PostMapping("/codes/confirm")
  String confirm(
      @RequestParam(defaultValue = "") String code,
      HttpSession session,
      RedirectAttributes redirect) {
    AppUser user = account.get();
    String secret = (String) session.getAttribute(PENDING_SECRET);
    if (secret == null) {
      return REDIRECT;
    }
    try {
      redirect.addFlashAttribute("recoveryCodes", totp.enable(user, secret, code));
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
      return REDIRECT + "/codes";
    }
    session.removeAttribute(PENDING_SECRET);
    redirect.addFlashAttribute("flash", "Weryfikacja kodem jest włączona.");
    return REDIRECT;
  }

  @PostMapping("/codes/renew")
  String renew(@RequestParam(defaultValue = "") String code, RedirectAttributes redirect) {
    AppUser user = account.get();
    try {
      limited(user);
      redirect.addFlashAttribute("recoveryCodes", totp.renewRecoveryCodes(user, code));
      protection.codeAccepted(user.getEmail());
      redirect.addFlashAttribute("flash", "Utworzono nowe kody zapasowe. Dawne już nie działają.");
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return REDIRECT;
  }

  @PostMapping("/codes/disable")
  String disable(@RequestParam(defaultValue = "") String code, RedirectAttributes redirect) {
    AppUser user = account.get();
    try {
      limited(user);
      totp.disable(user, code);
      protection.codeAccepted(user.getEmail());
      redirect.addFlashAttribute("flash", "Weryfikacja kodem jest wyłączona.");
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return REDIRECT;
  }

  /** Usuwa klucz dostępu właściciela serwisu. Ostatniego nie da się usunąć (R-AUTH-9). */
  @PostMapping("/passkeys/delete")
  String deletePasskey(@RequestParam String id, RedirectAttributes redirect) {
    AppUser user = account.get();
    try {
      passkeys.remove(user.getEmail(), id);
      redirect.addFlashAttribute("flash", "Usunięto klucz dostępu.");
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return REDIRECT;
  }

  private void limited(AppUser user) {
    if (!protection.tryCode(user.getEmail())) {
      throw new RuleViolationException(AbuseProtection.CODES_BLOCKED);
    }
  }
}
