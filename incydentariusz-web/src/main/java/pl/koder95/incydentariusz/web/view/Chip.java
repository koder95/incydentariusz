package pl.koder95.incydentariusz.web.view;

import pl.koder95.incydentariusz.federation.InformantStatus;
import pl.koder95.incydentariusz.federation.RequestState;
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
      case CRITICAL -> new Chip(severity.label(), DANGER);
      case HIGH -> new Chip(severity.label(), ORANGE);
      case MEDIUM -> new Chip(severity.label(), WARNING);
      case LOW -> new Chip(severity.label(), PRIMARY);
      case INFORMATIONAL -> new Chip(severity.label(), DEFAULT);
    };
  }

  public static Chip of(IncidentStatus status) {
    return switch (status) {
      case DRAFT -> new Chip(status.label(), DEFAULT);
      case PUBLISHED -> new Chip(status.label(), PRIMARY);
      case INVESTIGATING -> new Chip(status.label(), WARNING);
      case MITIGATED -> new Chip(status.label(), SECONDARY);
      case RESOLVED -> new Chip(status.label(), SUCCESS);
      case REJECTED -> new Chip(status.label(), DEFAULT);
    };
  }

  /** Status „Opublikowany” w oczach zespołu, który ma określić słabość (R-VULN-7). */
  public static Chip identifyingWeakness() {
    return new Chip("Określanie słabości", PRIMARY);
  }

  public static Chip of(RemediationStatus status) {
    return switch (status) {
      case SUSPECTED -> new Chip(status.label(), WARNING);
      case CONFIRMED -> new Chip(status.label(), DANGER);
      case REMEDIATED -> new Chip(status.label(), SUCCESS);
      case NOT_AFFECTED -> new Chip(status.label(), DEFAULT);
      case RISK_ACCEPTED -> new Chip(status.label(), SECONDARY);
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

  public static Chip of(RequestState state) {
    return switch (state) {
      case WAITING -> new Chip("Oczekuje", WARNING);
      case ACCEPTED -> new Chip("Przyjęte", SUCCESS);
      case REFUSED -> new Chip("Odrzucone", DANGER);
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
