package pl.koder95.incydentariusz.user;

/**
 * Rola użytkownika. Każda kolejna rola obejmuje uprawnienia poprzednich.
 *
 * <p>Egzekwowanie ról w aplikacji powstanie w kamieniu milowym 4.
 */
public enum Role {

  /** Czytelnik: przegląda opublikowane incydenty i subskrybuje powiadomienia. */
  READER,

  /** Zgłaszający: tworzy szkice incydentów, które publikuje analityk. */
  REPORTER,

  /** Analityk: publikuje i edytuje incydenty, prowadzi diagnozę i naprawę CVE/CWE. */
  ANALYST,

  /** Administrator: zarządza użytkownikami, organizacjami i zastrzeżonymi slugami. */
  ADMIN
}
