package pl.koder95.incydentariusz.incident;

import pl.koder95.incydentariusz.common.RuleViolationException;

/** Zmiana statusu wymaga najpierw podpięcia słabości CWE do incydentu (R-VULN-7). */
public class WeaknessRequiredException extends RuleViolationException {

  public WeaknessRequiredException(IncidentStatus target) {
    super(
        ("Zanim zmienisz status na „%s”, wskaż prawdopodobną przyczynę incydentu: podepnij co"
                + " najmniej jedno CWE. Wystarczy szacunek, np. ogólne CWE-20 albo CWE-284; po"
                + " analizie możesz go zmienić.")
            .formatted(target.label()));
  }
}
