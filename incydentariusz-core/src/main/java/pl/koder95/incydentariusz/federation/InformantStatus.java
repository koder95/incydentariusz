package pl.koder95.incydentariusz.federation;

/**
 * Stan informatora ({@code INF-NNNN}) w centralnym rejestrze.
 *
 * <p>Od stanu zależy, czy informator może synchronizować dane z centralą. Zmiany stanu wykonuje
 * administrator centrali.
 */
public enum InformantStatus {

  /**
   * Informator zarejestrowany, ale jeszcze niezatwierdzony. Ma przydzielony numer i token, lecz
   * centrala nie przyjmuje od niego zmian ani ich mu nie wydaje.
   */
  PENDING,

  /** Informator aktywny: może wysyłać incydenty swoich organizacji i pobierać kanał zmian. */
  ACTIVE,

  /**
   * Informator zawieszony, np. po kompromitacji tokenu. Wysyłanie i pobieranie są zablokowane, a
   * dane przyjęte wcześniej pozostają w rejestrze.
   */
  SUSPENDED
}
