package pl.koder95.incydentariusz.incident;

/**
 * Typ wpisu osi czasu incydentu, wg faz obsługi incydentu z NIST SP 800-61.
 *
 * <p>Wpisy dokumentują przebieg reakcji na incydent. Kolejność stałych odpowiada kolejności faz,
 * ale wpisy różnych typów mogą się przeplatać.
 */
public enum TimelineEntryType {

  /** Wykrycie: zauważenie zdarzenia, np. alert monitoringu lub zgłoszenie użytkownika. */
  DETECTION,

  /** Analiza: ustalanie zakresu, przyczyny i skutków incydentu. */
  ANALYSIS,

  /** Ograniczenie: odizolowanie dotkniętych systemów i zatrzymanie rozprzestrzeniania. */
  CONTAINMENT,

  /** Usunięcie: likwidacja przyczyny, np. złośliwego oprogramowania lub podatności. */
  ERADICATION,

  /** Przywrócenie: powrót systemów do normalnego działania i weryfikacja. */
  RECOVERY,

  /** Notatka spoza faz NIST, np. komunikacja z klientami lub ustalenia organizacyjne. */
  NOTE
}
