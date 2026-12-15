package pl.koder95.incydentariusz.notification;

/** Rodzaj zdarzenia, o którym powiadamiamy. */
public enum NotificationEvent {

  /** Opublikowano incydent. */
  PUBLISHED,

  /** Zmienił się status opublikowanego incydentu. */
  STATUS_CHANGED;

  /** Polska nazwa do wyświetlenia. */
  public String label() {
    return switch (this) {
      case PUBLISHED -> "Nowy incydent";
      case STATUS_CHANGED -> "Zmiana statusu";
    };
  }
}
