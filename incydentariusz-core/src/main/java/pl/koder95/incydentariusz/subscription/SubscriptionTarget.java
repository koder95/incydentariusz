package pl.koder95.incydentariusz.subscription;

/** Co można subskrybować. */
public enum SubscriptionTarget {

  /** Wszystkie incydenty organizacji. */
  ORGANIZATION,

  /** Incydenty dotyczące projektu organizacji. */
  PROJECT,

  /** Incydenty grupy organizacji. */
  INCIDENT_GROUP,

  /** Zmiany jednego incydentu („Obserwuj”). */
  INCIDENT;

  /** Polska nazwa do wyświetlenia. */
  public String label() {
    return switch (this) {
      case ORGANIZATION -> "Organizacja";
      case PROJECT -> "Projekt";
      case INCIDENT_GROUP -> "Grupa incydentów";
      case INCIDENT -> "Incydent";
    };
  }
}
