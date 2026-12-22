package pl.koder95.incydentariusz.notification;

/** Rodzaj zdarzenia, o którym powiadamiamy. */
public enum NotificationEvent {

  /** Opublikowano incydent. */
  PUBLISHED,

  /** Zmienił się status opublikowanego incydentu. */
  STATUS_CHANGED,

  /** Opublikowano raport naprawczy CVE/CWE. */
  REMEDIATION_PUBLISHED;

  /**
   * Czy zdarzenie dotyczy szczegółów incydentu. O takim zdarzeniu wiedzą tylko osoby, które widzą
   * szczegóły (R-INC-8).
   */
  public boolean concernsDetails() {
    return this == REMEDIATION_PUBLISHED;
  }

  /** Polska nazwa do wyświetlenia. */
  public String label() {
    return switch (this) {
      case PUBLISHED -> "Nowy incydent";
      case STATUS_CHANGED -> "Zmiana statusu";
      case REMEDIATION_PUBLISHED -> "Raport naprawczy";
    };
  }
}
