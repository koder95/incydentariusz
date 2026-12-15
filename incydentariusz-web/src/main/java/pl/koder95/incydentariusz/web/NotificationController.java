package pl.koder95.incydentariusz.web;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.notification.Notification;
import pl.koder95.incydentariusz.notification.NotificationService;
import pl.koder95.incydentariusz.subscription.FollowedTarget;
import pl.koder95.incydentariusz.subscription.NotificationChannel;
import pl.koder95.incydentariusz.subscription.SubscriptionService;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.web.security.CurrentAccount;
import pl.koder95.incydentariusz.web.view.Chip;
import pl.koder95.incydentariusz.web.view.ViewMapper;
import pl.koder95.incydentariusz.web.view.Views;
import pl.koder95.incydentariusz.web.view.Views.Option;
import pl.koder95.incydentariusz.web.view.Views.Tab;

/** Skrzynka powiadomień i ustawienia subskrypcji zalogowanego konta. */
@Controller
class NotificationController {

  static final int PAGE_SIZE = 30;

  private final NotificationService notifications;
  private final SubscriptionService subscriptions;
  private final CurrentAccount account;
  private final ViewMapper views;

  NotificationController(
      NotificationService notifications,
      SubscriptionService subscriptions,
      CurrentAccount account,
      ViewMapper views) {
    this.notifications = notifications;
    this.subscriptions = subscriptions;
    this.account = account;
    this.views = views;
  }

  @GetMapping("/account/notifications")
  String notifications(@RequestParam(defaultValue = "0") int page, Model model) {
    AppUser user = account.get();
    Page<Notification> found =
        notifications.inbox(user, PageRequest.of(Math.max(page, 0), PAGE_SIZE));
    model.addAttribute("pageTitle", "Powiadomienia");
    model.addAttribute("notifications", found.map(this::view).getContent());
    model.addAttribute("hasUnread", notifications.unreadCount(user) > 0);
    model.addAttribute("newerPage", found.hasPrevious() ? found.getNumber() - 1 : null);
    model.addAttribute("olderPage", found.hasNext() ? found.getNumber() + 1 : null);
    tabs(user, model, false);
    return "account/notifications";
  }

  /** Oznacza powiadomienie jako przeczytane i prowadzi do incydentu. */
  @GetMapping("/account/notifications/{id}")
  String open(@PathVariable long id) {
    return "redirect:/incidents/" + notifications.open(account.get(), id);
  }

  @PostMapping("/account/notifications/read-all")
  String readAll(RedirectAttributes redirect) {
    notifications.markAllRead(account.get());
    redirect.addFlashAttribute("flash", "Wszystkie powiadomienia oznaczono jako przeczytane.");
    return "redirect:/account/notifications";
  }

  @GetMapping("/account/subscriptions")
  String subscriptions(Model model) {
    AppUser user = account.get();
    model.addAttribute("pageTitle", "Subskrypcje");
    model.addAttribute(
        "subscriptions",
        subscriptions.list(user).stream().map(NotificationController::view).toList());
    model.addAttribute("channels", channels(user.getNotificationChannel()));
    tabs(user, model, true);
    return "account/subscriptions";
  }

  @PostMapping("/account/subscriptions/{id}")
  String configure(
      @PathVariable long id,
      @RequestParam(required = false) String minSeverity,
      @RequestParam String channel,
      RedirectAttributes redirect) {
    subscriptions.configure(
        account.get(), id, parse(Severity.class, minSeverity), channel(channel));
    redirect.addFlashAttribute("flash", "Zapisano ustawienia subskrypcji.");
    return "redirect:/account/subscriptions";
  }

  @PostMapping("/account/subscriptions/{id}/remove")
  String remove(@PathVariable long id, RedirectAttributes redirect) {
    subscriptions.remove(account.get(), id);
    redirect.addFlashAttribute("flash", "Usunięto subskrypcję.");
    return "redirect:/account/subscriptions";
  }

  @PostMapping("/account/preferences")
  String preferences(@RequestParam String channel, RedirectAttributes redirect) {
    subscriptions.changeDefaultChannel(account.get(), channel(channel));
    redirect.addFlashAttribute(
        "flash", "Zapisano domyślny kanał. Obowiązuje dla nowych subskrypcji.");
    return "redirect:/account/subscriptions";
  }

  private Views.Notification view(Notification n) {
    return view(n, views);
  }

  /** Powiadomienie do widoku (skrzynka, panel „Obserwowane” na stronie głównej). */
  static Views.Notification view(Notification n, ViewMapper views) {
    var incident = n.getIncident();
    return new Views.Notification(
        "/account/notifications/" + n.getId(),
        incident.getPublicId(),
        incident.getTitle(),
        n.getEventType().label(),
        n.getStatus().label(),
        views.display(n.getCreatedAt()),
        n.isUnread(),
        Chip.of(incident.getSeverity()));
  }

  private static Views.Subscription view(FollowedTarget target) {
    var s = target.subscription();
    List<Option> severities =
        Stream.concat(
                Stream.of(new Option("", "Wszystkie ważności", s.getMinSeverity() == null)),
                Arrays.stream(Severity.values())
                    .map(v ->
                        new Option(
                            v.name(),
                            v == Severity.CRITICAL ? v.label() : v.label() + " i poważniejsze",
                            v == s.getMinSeverity())))
            .toList();
    return new Views.Subscription(
        s.getId(),
        s.getTargetType().label(),
        target.name(),
        target.path(),
        severities,
        channels(s.getChannel()));
  }

  private static List<Option> channels(NotificationChannel selected) {
    return Arrays.stream(NotificationChannel.values())
        .map(c -> new Option(c.name(), c.label(), c == selected))
        .toList();
  }

  private void tabs(AppUser user, Model model, boolean subscriptionsActive) {
    model.addAttribute(
        "tabs",
        List.of(
            new Tab(
                "Powiadomienia",
                "/account/notifications",
                !subscriptionsActive,
                (int) notifications.unreadCount(user)),
            new Tab(
                "Subskrypcje",
                "/account/subscriptions",
                subscriptionsActive,
                subscriptions.list(user).size())));
  }

  private static NotificationChannel channel(String value) {
    NotificationChannel parsed = parse(NotificationChannel.class, value);
    if (parsed == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Wybierz kanał powiadomień.");
    }
    return parsed;
  }

  private static <E extends Enum<E>> E parse(Class<E> type, String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    try {
      return Enum.valueOf(type, value);
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nieznana wartość: " + value);
    }
  }
}
