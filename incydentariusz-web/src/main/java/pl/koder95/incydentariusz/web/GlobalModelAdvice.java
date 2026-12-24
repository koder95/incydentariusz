package pl.koder95.incydentariusz.web;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Locale;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.LegalProperties;
import pl.koder95.incydentariusz.notification.NotificationService;
import pl.koder95.incydentariusz.task.TaskService;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.Role;
import pl.koder95.incydentariusz.web.security.CurrentAccount;
import pl.koder95.incydentariusz.web.view.Views.Instance;

/** Dane wspólne dla layoutu: zalogowany użytkownik, token CSRF, aktywna sekcja nawigacji. */
@ControllerAdvice
public class GlobalModelAdvice {

  private final IncydentariuszProperties properties;
  private final LegalProperties legal;
  private final CurrentAccount account;
  private final NotificationService notifications;
  private final TaskService tasks;

  GlobalModelAdvice(
      IncydentariuszProperties properties,
      LegalProperties legal,
      CurrentAccount account,
      NotificationService notifications,
      TaskService tasks) {
    this.tasks = tasks;
    this.properties = properties;
    this.legal = legal;
    this.account = account;
    this.notifications = notifications;
  }

  /** Zalogowany użytkownik albo {@code null} (w szablonie: {@code {{#currentUser}}}). */
  @ModelAttribute("currentUser")
  CurrentUser currentUser() {
    AppUser user = account.get();
    if (user == null) {
      return null;
    }
    String name = user.getDisplayName();
    return new CurrentUser(
        name,
        user.getEmail(),
        name.substring(0, 1).toUpperCase(Locale.ROOT),
        user.getRole() == Role.ADMIN,
        (int) Math.min(notifications.unreadCount(user), Integer.MAX_VALUE),
        tasks.hasAssigned(user),
        properties.isCentral() && user.getRole() == Role.ADMIN);
  }

  /**
   * Komunikaty po przekierowaniu (flash). Bez nich szablon i tak odwołuje się do kluczy, więc
   * domyślnie są puste; atrybuty flash ustawione przez kontroler mają pierwszeństwo.
   */
  @ModelAttribute
  void flash(Model model) {
    if (!model.containsAttribute("flash")) {
      model.addAttribute("flash", null);
    }
    if (!model.containsAttribute("flashError")) {
      model.addAttribute("flashError", null);
    }
  }

  /** Kto prowadzi serwis (stopka każdej strony). */
  @ModelAttribute("operator")
  String operator() {
    return legal.operator();
  }

  /** Przypomnienie dla administracji o brakujących danych operatora (R-LAW-1). */
  @ModelAttribute("legalMissing")
  LegalMissing legalMissing() {
    AppUser user = legal.isComplete() ? null : account.get();
    return user == null || user.getRole() != Role.ADMIN
        ? null
        : new LegalMissing(!legal.allowsRegistration());
  }

  /** Tytuł domyślny; kontrolery go nadpisują, bez własnego tytułu są tylko strony błędów. */
  @ModelAttribute("pageTitle")
  String pageTitle() {
    return "Błąd";
  }

  /** Token CSRF do formularzy POST ({@code {{#csrf}}...{{/csrf}}}). */
  @ModelAttribute("csrf")
  CsrfToken csrf(HttpServletRequest request) {
    return (CsrfToken) request.getAttribute(CsrfToken.class.getName());
  }

  @ModelAttribute("nav")
  Nav nav(HttpServletRequest request) {
    String path = request.getRequestURI();
    return new Nav(
        "/".equals(path),
        path.startsWith("/incidents"),
        path.startsWith("/orgs") || path.startsWith("/projects"),
        path.startsWith("/cve") || path.startsWith("/cwe"),
        path.startsWith("/informants"),
        path.startsWith("/taxonomy"));
  }

  @ModelAttribute("instance")
  Instance instance() {
    return properties.isCentral()
        ? new Instance("CENTRAL", "Centralny rejestr", null)
        : new Instance("INFORMANT", "Informator", null);
  }

  public record LegalMissing(boolean closed) {}

  public record CurrentUser(
      String name,
      String email,
      String initial,
      boolean admin,
      int unread,
      boolean assigned,
      boolean registry) {
    public boolean hasUnread() {
      return unread > 0;
    }
  }

  public record Nav(
      boolean home,
      boolean incidents,
      boolean orgs,
      boolean vulnerabilities,
      boolean informants,
      boolean taxonomy) {}
}
