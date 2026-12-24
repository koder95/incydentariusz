package pl.koder95.incydentariusz.web;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.LegalProperties;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.moderation.ContentReportService;
import pl.koder95.incydentariusz.moderation.ReportReason;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.web.security.AbuseProtection;
import pl.koder95.incydentariusz.web.security.CurrentAccount;

/** Publiczny formularz zgłoszenia treści (R-LAW-6); nie wymaga konta. */
@Controller
class ContentReportController {

  private final ContentReportService reports;
  private final AbuseProtection protection;
  private final CurrentAccount account;
  private final IncydentariuszProperties properties;
  private final LegalProperties legal;

  ContentReportController(
      ContentReportService reports,
      AbuseProtection protection,
      CurrentAccount account,
      IncydentariuszProperties properties,
      LegalProperties legal) {
    this.reports = reports;
    this.protection = protection;
    this.account = account;
    this.properties = properties;
    this.legal = legal;
  }

  /** Powód do wyboru w formularzu. */
  record Reason(String value, String label, boolean selected) {}

  /**
   * @param address adres zgłaszanej strony; wypełnia go odnośnik „Zgłoś treść”
   */
  @GetMapping("/report")
  String form(@RequestParam(defaultValue = "") String address, Model model) {
    AppUser user = account.get();
    return form(
        new ContentReportService.Submission(
            address.startsWith("/") ? properties.baseUrl() + address : address,
            null,
            "",
            "",
            user == null ? "" : user.getEmail(),
            false),
        null,
        model);
  }

  @PostMapping("/report")
  String submit(
      @RequestParam(defaultValue = "") String address,
      @RequestParam(defaultValue = "") String reason,
      @RequestParam(defaultValue = "") String explanation,
      @RequestParam(defaultValue = "") String name,
      @RequestParam(defaultValue = "") String email,
      @RequestParam(defaultValue = "false") boolean goodFaith,
      HttpServletRequest request,
      RedirectAttributes redirect,
      Model model) {
    var form =
        new ContentReportService.Submission(
            address, reason(reason), explanation, name, email, goodFaith);
    try {
      if (!protection.tryReport(request)) {
        throw new RuleViolationException(
            "Za dużo zgłoszeń z tego adresu. Spróbuj za godzinę albo napisz do prowadzących.");
      }
      long number = reports.submit(form, account.get());
      redirect.addFlashAttribute(
          "flash",
          "Przyjęto zgłoszenie nr "
              + number
              + (email.isBlank() ? "." : ". Potwierdzenie i decyzję wyślemy e-mailem."));
      return "redirect:/report";
    } catch (RuleViolationException e) {
      return form(form, e.getMessage(), model);
    }
  }

  private String form(ContentReportService.Submission form, String error, Model model) {
    model.addAttribute("pageTitle", "Zgłoś treść");
    model.addAttribute("reportError", error);
    model.addAttribute("form", form);
    List<Reason> reasons =
        Arrays.stream(ReportReason.values())
            .map(r -> new Reason(r.name(), r.label(), r == form.reason()))
            .toList();
    model.addAttribute("reasons", reasons);
    model.addAttribute(
        "anonymousReason", ReportReason.CHILD_ABUSE.label().toLowerCase(Locale.ROOT));
    model.addAttribute("contact", legal.email());
    model.addAttribute("maxExplanation", String.valueOf(ContentReportService.MAX_EXPLANATION));
    return "legal/report";
  }

  private static ReportReason reason(String value) {
    return Arrays.stream(ReportReason.values())
        .filter(r -> r.name().equals(value))
        .findFirst()
        .orElse(null);
  }
}
