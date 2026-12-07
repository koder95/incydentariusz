package pl.koder95.incydentariusz.incident;

/**
 * Ocena ważności incydentu.
 *
 * <p>Stałe są uporządkowane od najpoważniejszej do najmniej poważnej, więc {@link #ordinal()} da
 * się porównywać: mniejsza wartość oznacza poważniejszy incydent. Na tej kolejności opiera się
 * filtr minimalnej ważności w subskrypcjach.
 */
public enum Severity {

  /**
   * Krytyczna: aktywna kompromitacja, wyciek danych lub zdalne wykonanie kodu w systemie
   * produkcyjnym. Wymaga natychmiastowej reakcji.
   */
  CRITICAL,

  /** Wysoka: poważny wpływ na poufność, integralność lub dostępność, ograniczony zakresem. */
  HIGH,

  /** Średnia: realne zagrożenie, którego wykorzystanie wymaga dodatkowych warunków. */
  MEDIUM,

  /** Niska: niewielki wpływ albo zagrożenie trudne do wykorzystania. */
  LOW,

  /** Informacyjna: zdarzenie bez bezpośredniego wpływu, odnotowane dla porządku. */
  INFORMATIONAL
}
