package pl.koder95.incydentariusz.moderation;

/** Rozstrzygnięcie zgłoszenia treści. */
public enum ReportDecision {
  DISMISSED("Bez działań", "Nie stwierdziliśmy naruszenia, więc treść zostaje bez zmian."),
  BLOCKED("Zablokowano incydent", "Zablokowaliśmy zgłoszoną treść. Nie jest już publiczna."),
  ACTED("Podjęto inne działania", "Podjęliśmy działania w sprawie zgłoszonej treści.");

  private final String label;
  private final String message;

  ReportDecision(String label, String message) {
    this.label = label;
    this.message = message;
  }

  public String label() {
    return label;
  }

  /** Zdanie do wiadomości o decyzji. */
  String message() {
    return message;
  }
}
