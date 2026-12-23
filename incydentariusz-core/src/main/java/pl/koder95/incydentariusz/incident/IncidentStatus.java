package pl.koder95.incydentariusz.incident;

import java.util.Set;

/**
 * Cykl życia incydentu.
 *
 * <p>Typowa ścieżka: {@link #DRAFT} → {@link #PUBLISHED} → {@link #INVESTIGATING} → {@link
 * #MITIGATED} → {@link #RESOLVED}. Zgłoszenie może zostać odrzucone ({@link #REJECTED}). Publicznie
 * widoczne są wszystkie statusy poza {@link #DRAFT}. Dozwolone przejścia opisuje {@link
 * #allowedTransitions()}.
 */
public enum IncidentStatus {

  /**
   * Szkic widoczny tylko dla autora i analityków. Nie trafia na listy publiczne, do powiadomień ani
   * do synchronizacji z centralą.
   */
  DRAFT,

  /** Incydent opublikowany: potwierdzony i ujawniony, ale analiza jeszcze się nie zaczęła. */
  PUBLISHED,

  /** Trwa analiza: ustalanie przyczyny, zakresu i skutków incydentu. */
  INVESTIGATING,

  /**
   * Skutki ograniczone, np. podatny komponent odizolowany lub obejście wdrożone, ale naprawa nie
   * jest zakończona. Od tego statusu można opublikować raport naprawczy CVE/CWE.
   */
  MITIGATED,

  /** Incydent zamknięty: przyczyna usunięta, a systemy przywrócone do normalnego działania. */
  RESOLVED,

  /** Zgłoszenie odrzucone, np. fałszywy alarm albo duplikat innego incydentu. */
  REJECTED;

  /**
   * Czy incydent w tym statusie jest widoczny publicznie.
   *
   * @return {@code true} dla każdego statusu poza {@link #DRAFT}
   */
  /** Polska nazwa do wyświetlenia (strony, e-maile). */
  public String label() {
    return switch (this) {
      case DRAFT -> "Szkic";
      case PUBLISHED -> "Opublikowany";
      case INVESTIGATING -> "W analizie";
      case MITIGATED -> "Złagodzony";
      case RESOLVED -> "Rozwiązany";
      case REJECTED -> "Odrzucony";
    };
  }

  public boolean isPublic() {
    return this != DRAFT;
  }

  /** Czy incydent jest zakończony: rozwiązany albo odrzucony. */
  public boolean isClosed() {
    return this == RESOLVED || this == REJECTED;
  }

  /**
   * Statusy, do których można przejść z bieżącego.
   *
   * <p>Szkic można tylko opublikować; niepotrzebny szkic się usuwa, bo odrzucenie ujawniłoby go
   * publicznie. Incydent rozwiązany lub odrzucony można ponownie otworzyć ({@link #INVESTIGATING}).
   *
   * @return niemodyfikowalny zbiór statusów docelowych
   */
  public Set<IncidentStatus> allowedTransitions() {
    return switch (this) {
      case DRAFT -> Set.of(PUBLISHED);
      case PUBLISHED -> Set.of(INVESTIGATING, MITIGATED, RESOLVED, REJECTED);
      case INVESTIGATING -> Set.of(MITIGATED, RESOLVED, REJECTED);
      case MITIGATED -> Set.of(INVESTIGATING, RESOLVED);
      case RESOLVED, REJECTED -> Set.of(INVESTIGATING);
    };
  }

  /**
   * Czy przejście do wskazanego statusu wymaga określonej słabości, czyli podpiętego CWE
   * (R-VULN-7). Dotyczy wejścia do analizy z publikacji i ponownego otwarcia odrzuconego incydentu.
   *
   * @param target status docelowy
   * @return {@code true}, gdy bez CWE przejście ma być odrzucone
   */
  public boolean needsWeaknessBefore(IncidentStatus target) {
    return (this == PUBLISHED || this == REJECTED) && target != REJECTED;
  }

  /**
   * Czy incydent jest już po etapie określania słabości i musi mieć co najmniej jedno CWE
   * (R-VULN-7).
   */
  public boolean keepsWeakness() {
    return this == INVESTIGATING || this == MITIGATED || this == RESOLVED;
  }

  /**
   * Czy można przejść z bieżącego statusu do wskazanego.
   *
   * @param target status docelowy
   * @return {@code true}, gdy przejście jest dozwolone
   */
  public boolean canTransitionTo(IncidentStatus target) {
    return allowedTransitions().contains(target);
  }
}
