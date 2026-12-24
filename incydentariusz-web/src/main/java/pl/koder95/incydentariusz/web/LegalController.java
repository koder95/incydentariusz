package pl.koder95.incydentariusz.web;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pl.koder95.incydentariusz.common.LegalProperties;
import pl.koder95.incydentariusz.user.AccountService;
import pl.koder95.incydentariusz.web.security.CurrentAccount;

/** Strony prawne (R-LAW-2) i akceptacja zmienionego regulaminu (R-LAW-3). */
@Controller
class LegalController {

  private final LegalTexts texts;
  private final LegalProperties legal;
  private final AccountService accounts;
  private final CurrentAccount account;

  LegalController(
      LegalTexts texts, LegalProperties legal, AccountService accounts, CurrentAccount account) {
    this.texts = texts;
    this.legal = legal;
    this.accounts = accounts;
    this.account = account;
  }

  @GetMapping("/privacy")
  String privacy(Model model) {
    return page(LegalTexts.Page.PRIVACY, model);
  }

  @GetMapping("/terms")
  String terms(Model model) {
    return page(LegalTexts.Page.TERMS, model);
  }

  @GetMapping("/contact")
  String contact(Model model) {
    return page(LegalTexts.Page.CONTACT, model);
  }

  @GetMapping("/accessibility")
  String accessibility(Model model) {
    return page(LegalTexts.Page.ACCESSIBILITY, model);
  }

  @GetMapping(TermsGate.PATH)
  String pending(Model model) {
    if (!accounts.awaitsTerms(account.get())) {
      return "redirect:/";
    }
    model.addAttribute("pageTitle", "Nowy regulamin");
    model.addAttribute("firstTime", account.get().getTermsVersion() == null);
    model.addAttribute("minimumAge", LegalProperties.MINIMUM_AGE);
    model.addAttribute("text", texts.html(LegalTexts.Page.TERMS));
    return "legal/accept";
  }

  @PostMapping(TermsGate.PATH)
  String accept(RedirectAttributes redirect) {
    accounts.acceptTerms(account.get());
    redirect.addFlashAttribute("flash", "Zapisano akceptację regulaminu.");
    return "redirect:/";
  }

  private String page(LegalTexts.Page page, Model model) {
    model.addAttribute("pageTitle", page.title());
    model.addAttribute("text", texts.html(page));
    model.addAttribute("version", page == LegalTexts.Page.TERMS ? legal.termsVersion() : null);
    return "legal/page";
  }
}
