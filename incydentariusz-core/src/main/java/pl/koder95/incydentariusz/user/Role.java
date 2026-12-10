package pl.koder95.incydentariusz.user;

/**
 * Rola konta w całej instancji. Uprawnienia do incydentów konkretnej organizacji wynikają z
 * członkostwa w niej ({@link pl.koder95.incydentariusz.organization.MemberRole}).
 */
public enum Role {

  /** Czytelnik: przegląda opublikowane incydenty i subskrybuje powiadomienia. */
  READER,

  /** Administrator instancji: wszystkie organizacje, użytkownicy i zastrzeżone slugi. */
  ADMIN
}
