package pl.koder95.incydentariusz.incident;

/**
 * Cykl życia incydentu.
 *
 * <p>Typowa ścieżka: {@link #DRAFT} → {@link #PUBLISHED} → {@link #INVESTIGATING} → {@link
 * #MITIGATED} → {@link #RESOLVED}. Zgłoszenie może zostać odrzucone ({@link #REJECTED}). Publicznie
 * widoczne są wszystkie statusy poza {@link #DRAFT}.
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
  public boolean isPublic() {
    return this != DRAFT;
  }
}
