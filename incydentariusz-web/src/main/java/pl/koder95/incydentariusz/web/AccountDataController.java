package pl.koder95.incydentariusz.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pl.koder95.incydentariusz.account.AccountDataService;
import pl.koder95.incydentariusz.common.DomainException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.user.AccountService;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.EmailChangeService;
import pl.koder95.incydentariusz.user.Role;
import pl.koder95.incydentariusz.user.TotpService;
import pl.koder95.incydentariusz.web.security.AbuseProtection;
import pl.koder95.incydentariusz.web.security.CurrentAccount;
import tools.jackson.databind.json.JsonMapper;

/** „Twoje dane”: kopia, poprawianie i usunięcie konta (R-LAW-4). */
@Controller
class AccountDataController {

  private static final String REDIRECT = "redirect:" + AccountTabs.DATA;

  private final CurrentAccount account;
  private final AccountService accounts;
  private final AccountDataService data;
  private final EmailChangeService emails;
  private final TotpService totp;
  private final AbuseProtection protection;
  private final AccountTabs tabs;
  private final JsonMapper json;

  AccountDataController(
      CurrentAccount account,
      AccountService accounts,
      AccountDataService data,
      EmailChangeService emails,
      TotpService totp,
      AbuseProtection protection,
      AccountTabs tabs,
      JsonMapper json) {
    this.account = account;
    this.accounts = accounts;
    this.data = data;
    this.emails = emails;
    this.totp = totp;
    this.protection = protection;
    this.tabs = tabs;
    this.json = json;
  }

  @GetMapping(AccountTabs.DATA)
  String overview(Model model) {
    AppUser user = account.get();
    model.addAttribute("pageTitle", "Twoje dane");
    model.addAttribute("accountName", user.getDisplayName());
    model.addAttribute("accountEmail", user.getEmail());
    model.addAttribute("configured", user.getRole() == Role.ADMIN);
    model.addAttribute("needsCode", totp.isEnabled(user));
    tabs.add(user, model, AccountTabs.DATA);
    return "account/data";
  }

  @GetMapping(AccountTabs.DATA + "/export")
  ResponseEntity<byte[]> export() {
    byte[] body =
        json.writerWithDefaultPrettyPrinter().writeValueAsBytes(data.export(account.get()));
    return ResponseEntity.ok()
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            ContentDisposition.attachment()
                .filename("incydentariusz-moje-dane.json")
                .build()
                .toString())
        .contentType(MediaType.APPLICATION_JSON)
        .body(body);
  }

  @PostMapping(AccountTabs.DATA + "/name")
  String rename(@RequestParam(defaultValue = "") String displayName, RedirectAttributes redirect) {
    try {
      accounts.rename(account.get(), displayName);
      redirect.addFlashAttribute("flash", "Zmieniono nazwę.");
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return REDIRECT;
  }

  @PostMapping(AccountTabs.DATA + "/email")
  String email(
      @RequestParam(defaultValue = "") String email,
      @RequestParam(defaultValue = "") String password,
      RedirectAttributes redirect) {
    AppUser user = account.get();
    try {
      confirm(user, password, null);
      emails.request(user, email);
      redirect.addFlashAttribute(
          "flash",
          "Jeśli nowy adres jest wolny, czeka na nim link. Adres zmieni się po jego otwarciu.");
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return REDIRECT;
  }

  /** Link z e-maila. Działa bez logowania: potwierdza, że nowa skrzynka należy do tej osoby. */
  @GetMapping("/email/confirm")
  String confirmEmail(@RequestParam(defaultValue = "") String token, RedirectAttributes redirect) {
    if (emails.confirm(token)) {
      redirect.addFlashAttribute("flash", "Zmieniono adres. Zaloguj się nowym adresem.");
    } else {
      redirect.addFlashAttribute(
          "flashError", "Link jest nieważny albo wygasł. Poproś o zmianę adresu jeszcze raz.");
    }
    return "redirect:/login";
  }

  @PostMapping(AccountTabs.DATA + "/delete")
  String delete(
      @RequestParam(defaultValue = "") String password,
      @RequestParam(defaultValue = "") String code,
      Authentication authentication,
      HttpServletRequest request,
      HttpServletResponse response,
      RedirectAttributes redirect) {
    AppUser user = account.get();
    try {
      confirm(user, password, code);
      data.delete(user.getId());
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
      return REDIRECT;
    }
    new SecurityContextLogoutHandler().logout(request, response, authentication);
    return "redirect:/account-deleted";
  }

  @GetMapping("/account-deleted")
  String deleted(Model model) {
    model.addAttribute("pageTitle", "Konto usunięte");
    return "account/deleted";
  }

  /** Hasło (i kod, gdy jest włączony) chroni przed kimś, kto zastał otwartą sesję. */
  private void confirm(AppUser user, String password, String code) {
    if (!protection.tryCode(user.getEmail())) {
      throw new RuleViolationException(AbuseProtection.CODES_BLOCKED);
    }
    if (!accounts.isPassword(user, password)) {
      throw new RuleViolationException("Nieprawidłowe hasło.");
    }
    if (code != null && totp.isEnabled(user) && !totp.verify(user, code)) {
      throw new RuleViolationException("Nieprawidłowy kod.");
    }
    protection.codeAccepted(user.getEmail());
  }
}
