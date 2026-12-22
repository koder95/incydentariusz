package pl.koder95.incydentariusz.incident;

/** Skąd wzięła się rewizja. */
public enum RevisionKind {
  /** Utworzenie szkicu. */
  CREATED,

  /** Stan incydentu starszego niż historia zmian. */
  BASELINE,

  /** Zmiana treści, statusu albo widoczności. */
  CHANGED
}
