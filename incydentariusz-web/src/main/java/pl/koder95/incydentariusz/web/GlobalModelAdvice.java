package pl.koder95.incydentariusz.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import pl.koder95.incydentariusz.web.mock.MockData;
import pl.koder95.incydentariusz.web.view.Views.Instance;

/** Dane wspólne dla layoutu: zalogowany użytkownik, token CSRF, aktywna sekcja nawigacji. */
@ControllerAdvice
public class GlobalModelAdvice {

  private final MockData data;

  GlobalModelAdvice(MockData data) {
    this.data = data;
  }

  /** Zalogowany użytkownik albo {@code null} (w szablonie: {@code {{#currentUser}}}). */
  @ModelAttribute("currentUser")
  CurrentUser currentUser() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
      return null;
    }
    boolean admin =
        auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    String name = auth.getName();
    return new CurrentUser(
        name, name.substring(0, 1).toUpperCase(), admin, data.unreadNotificationCount());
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
    return data.instance();
  }

  public record CurrentUser(String name, String initial, boolean admin, int unread) {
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
