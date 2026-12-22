package pl.koder95.incydentariusz.incident;

import pl.koder95.incydentariusz.common.RuleViolationException;

/** Zmiana statusu wymaga najpierw podpięcia słabości CWE do incydentu (R-VULN-7). */
public class WeaknessRequiredException extends RuleViolationException {

  public WeaknessRequiredException(IncidentStatus target) {
    super(
        "Zanim zmienisz status na „%s”, określ słabość: podepnij co najmniej jedno CWE. Wystarczy ogólne, np. CWE-20, CWE-284 albo CWE-707."
            .formatted(target.label()));
  }
}
