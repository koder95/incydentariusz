package pl.koder95.incydentariusz.subscription;

/**
 * Jak konto dostaje powiadomienia z subskrypcji. Powiadomienie w aplikacji powstaje zawsze; kanały
 * e-mail dokładają wiadomość. Stałe są uporządkowane od najsłabszego do najsilniejszego: gdy pasuje
 * kilka subskrypcji, wygrywa kanał o największym {@link #ordinal()}.
 */
public enum NotificationChannel {

  /** Tylko skrzynka powiadomień w aplikacji. */
  IN_APP,

  /** Skrzynka i jedno dzienne podsumowanie e-mail. */
  EMAIL_DIGEST,

  /** Skrzynka i e-mail od razu po zdarzeniu. */
  EMAIL_INSTANT;

  /** Polska nazwa do wyświetlenia. */
  public String label() {
    return switch (this) {
      case IN_APP -> "Tylko w aplikacji";
      case EMAIL_DIGEST -> "E-mail raz dziennie";
      case EMAIL_INSTANT -> "E-mail od razu";
    };
  }

  /** Silniejszy z dwóch kanałów. */
  public NotificationChannel strongest(NotificationChannel other) {
    return other == null || ordinal() >= other.ordinal() ? this : other;
  }
}
