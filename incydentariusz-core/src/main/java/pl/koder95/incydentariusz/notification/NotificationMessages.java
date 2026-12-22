package pl.koder95.incydentariusz.notification;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.stereotype.Component;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.subscription.FollowedTarget;

/**
 * Treść e-maili z powiadomieniami. Zawiera tylko dane publiczne nawet przy ukrytych szczegółach
 * (identyfikator, tytuł, organizacja, ważność, status) i link; bez opisu ani podsumowania.
 */
@Component
class NotificationMessages {

  private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d.MM.yyyy");

  private final IncydentariuszProperties properties;

  NotificationMessages(IncydentariuszProperties properties) {
    this.properties = properties;
  }

  String subject(Notification n) {
    Incident i = n.getIncident();
    return switch (n.getEventType()) {
      case PUBLISHED ->
          "[%s] Nowy incydent %s: %s"
              .formatted(i.getSeverity().label(), i.getPublicId(), i.getTitle());
      case STATUS_CHANGED ->
          "%s: %s (%s)".formatted(i.getPublicId(), n.getStatus().label(), i.getTitle());
      case REMEDIATION_PUBLISHED ->
          "%s: opublikowano raport naprawczy (%s)".formatted(i.getPublicId(), i.getTitle());
      case TIMELINE_ENTRY ->
          "%s: nowy wpis osi czasu (%s)".formatted(i.getPublicId(), i.getTitle());
    };
  }

  String instantBody(Notification n, FollowedTarget reason) {
    return """
    %s

    %s
    Szczegóły: %s

    Dostajesz tę wiadomość, bo subskrybujesz: %s.
    Wypisz się z tej subskrypcji: %s
    Wszystkie subskrypcje: %s
    """
        .formatted(
            headline(n),
            details(n.getIncident(), n),
            link(n.getIncident()),
            reason.name(),
            unsubscribeUrl(reason),
            manageUrl());
  }

  String digestSubject(List<Notification> list) {
    return "Incydentariusz: podsumowanie dnia (%d)".formatted(list.size());
  }

  String digestBody(List<Notification> list, List<FollowedTarget> digestSubscriptions) {
    StringBuilder body =
        new StringBuilder(
            "Zdarzenia z obserwowanych organizacji, projektów, grup i incydentów:\n\n");
    for (Notification n : list) {
      body.append("• ").append(headline(n)).append('\n');
      body.append("  ").append(details(n.getIncident(), n).replace("\n", "\n  ")).append('\n');
      body.append("  ").append(link(n.getIncident())).append("\n\n");
    }
    body.append("Dostajesz to podsumowanie raz dziennie. Wypisz się z wybranej subskrypcji:\n");
    for (FollowedTarget target : digestSubscriptions) {
      body.append("- ")
          .append(target.name())
          .append(": ")
          .append(unsubscribeUrl(target))
          .append('\n');
    }
    body.append("Wszystkie subskrypcje: ").append(manageUrl()).append('\n');
    return body.toString();
  }

  String unsubscribeUrl(FollowedTarget target) {
    return properties.baseUrl()
        + "/unsubscribe?token="
        + target.subscription().getUnsubscribeToken();
  }

  private String headline(Notification n) {
    Incident i = n.getIncident();
    return "%s · %s · %s".formatted(n.getEventType().label(), i.getPublicId(), i.getTitle());
  }

  private String details(Incident i, Notification n) {
    return "Organizacja: %s\nWażność: %s · Status: %s · %s"
        .formatted(
            i.getOwnerOrganization().getName(),
            i.getSeverity().label(),
            n.getStatus().label(),
            DATE.format(ZonedDateTime.ofInstant(n.getCreatedAt(), properties.timeZone())));
  }

  private String link(Incident i) {
    return properties.baseUrl() + "/incidents/" + i.getPublicId();
  }

  private String manageUrl() {
    return properties.baseUrl() + "/account/subscriptions";
  }
}
