package pl.koder95.incydentariusz.web;

import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.ui.Model;
import pl.koder95.incydentariusz.notification.NotificationService;
import pl.koder95.incydentariusz.subscription.SubscriptionService;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.web.view.Views.Tab;

/** Zakładki ustawień konta. */
@Component
class AccountTabs {

  static final String NOTIFICATIONS = "/account/notifications";
  static final String SUBSCRIPTIONS = "/account/subscriptions";
  static final String DATA = "/account/data";
  static final String SECURITY = "/account/security";

  private final NotificationService notifications;
  private final SubscriptionService subscriptions;

  AccountTabs(NotificationService notifications, SubscriptionService subscriptions) {
    this.notifications = notifications;
    this.subscriptions = subscriptions;
  }

  /** Dodaje zakładki z zaznaczoną bieżącą, podaną jako jej adres. */
  void add(AppUser user, Model model, String active) {
    model.addAttribute(
        "tabs",
        List.of(
            new Tab(
                "Powiadomienia",
                NOTIFICATIONS,
                NOTIFICATIONS.equals(active),
                (int) notifications.unreadCount(user)),
            new Tab(
                "Subskrypcje",
                SUBSCRIPTIONS,
                SUBSCRIPTIONS.equals(active),
                subscriptions.list(user).size()),
            new Tab("Bezpieczeństwo", SECURITY, SECURITY.equals(active), null),
            new Tab("Twoje dane", DATA, DATA.equals(active), null)));
  }
}
