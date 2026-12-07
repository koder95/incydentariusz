package pl.koder95.incydentariusz.incident;

/**
 * Rodzaj wskaźnika kompromitacji (IoC, <i>indicator of compromise</i>), czyli śladu pozostawionego
 * przez atak.
 *
 * <p>Typ określa sposób walidacji i normalizacji wartości. Pozwala też szukać incydentów
 * powiązanych przez wspólne wskaźniki.
 */
public enum IocType {

  /** Adres IPv4 lub IPv6, np. serwera C2 albo źródła ataku. */
  IP,

  /** Nazwa domeny, np. domena phishingowa lub serwer dowodzenia. */
  DOMAIN,

  /** Pełny adres URL, np. ścieżka, z której pobrano złośliwy ładunek. */
  URL,

  /** Szesnastkowy skrót pliku. */
  FILE_HASH,

  /** Wykorzystana tożsamość, np. adres e-mail, nr telefonu, etc. */
  IDENTITY,

  /** Nazwa lub ścieżka pliku, np. podejrzanego pliku wykonywalnego. */
  FILE,

  /** Wskaźnik innego rodzaju, opisany w notatce. */
  OTHER
}
