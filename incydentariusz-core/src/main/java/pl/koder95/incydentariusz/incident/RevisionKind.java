package pl.koder95.incydentariusz.incident;

/** Skąd wzięła się rewizja. */
public enum RevisionKind {
  /** Utworzenie szkicu. */
  CREATED,

  /** Pierwszy znany stan: incydent starszy niż historia zmian albo odebrany od informatora. */
  BASELINE,

  /** Zmiana treści, statusu albo widoczności. */
  CHANGED,

  /** Usunięcie treści przez administrację, także z wcześniejszych rewizji. */
  ERASED
}
