package pl.koder95.incydentariusz.web.view;

import pl.koder95.incydentariusz.federation.InformantStatus;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.incident.TimelineEntryType;
import pl.koder95.incydentariusz.vulnerability.RemediationStatus;

/**
 * Etykieta w stylu HeroUI „Chip”: tekst + klasy kolorów. Szablony Mustache nie mają logiki, więc
 * mapowanie wartości domenowych na wygląd odbywa się tutaj.
 *
 * @param label tekst wyświetlany
 * @param css klasy Tailwind (wariant koloru)
 */
public record Chip(String label, String css) {

  private static final String DANGER = "chip-danger";
  private static final String ORANGE = "chip-orange";
  private static final String WARNING = "chip-warning";
  private static final String PRIMARY = "chip-primary";
  private static final String SECONDARY = "chip-secondary";
  private static final String SUCCESS = "chip-success";
  private static final String DEFAULT = "chip-default";

  public static Chip of(Severity severity) {
    return switch (severity) {
      case CRITICAL -> new Chip("Krytyczny", DANGER);
      case HIGH -> new Chip("Wysoki", ORANGE);
      case MEDIUM -> new Chip("Średni", WARNING);
      case LOW -> new Chip("Niski", PRIMARY);
      case INFORMATIONAL -> new Chip("Informacyjny", DEFAULT);
    };
  }

  public static Chip of(IncidentStatus status) {
    return switch (status) {
      case DRAFT -> new Chip("Szkic", DEFAULT);
      case PUBLISHED -> new Chip("Opublikowany", PRIMARY);
      case INVESTIGATING -> new Chip("W analizie", WARNING);
      case MITIGATED -> new Chip("Złagodzony", SECONDARY);
      case RESOLVED -> new Chip("Rozwiązany", SUCCESS);
      case REJECTED -> new Chip("Odrzucony", DEFAULT);
    };
  }

  public static Chip of(RemediationStatus status) {
    return switch (status) {
      case SUSPECTED -> new Chip("Podejrzewane", WARNING);
      case CONFIRMED -> new Chip("Potwierdzone", DANGER);
      case REMEDIATED -> new Chip("Usunięte", SUCCESS);
      case NOT_AFFECTED -> new Chip("Nie dotyczy", DEFAULT);
      case RISK_ACCEPTED -> new Chip("Ryzyko zaakceptowane", SECONDARY);
    };
  }

  public static Chip of(TimelineEntryType type) {
    return switch (type) {
      case DETECTION -> new Chip("Wykrycie", DANGER);
      case ANALYSIS -> new Chip("Analiza", WARNING);
      case CONTAINMENT -> new Chip("Ograniczenie", ORANGE);
      case ERADICATION -> new Chip("Usunięcie", SECONDARY);
      case RECOVERY -> new Chip("Przywrócenie", SUCCESS);
      case NOTE -> new Chip("Notatka", DEFAULT);
    };
  }

  public static Chip of(InformantStatus status) {
    return switch (status) {
      case PENDING -> new Chip("Oczekuje", WARNING);
      case ACTIVE -> new Chip("Aktywny", SUCCESS);
      case SUSPENDED -> new Chip("Zawieszony", DANGER);
    };
  }
}
