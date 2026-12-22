package pl.koder95.incydentariusz.incident;

/** Decyzja centrali o powiązaniu incydentu z organizacją (R-INC-12). */
public enum AffectedDecision {
  /** Potwierdza powiązanie; organizacja nie może go już odrzucić. */
  CONFIRM,

  /** Ukrywa powiązanie przed osobami spoza zespołu incydentu i zarządców organizacji. */
  HIDE,

  /** Przywraca widoczność. */
  SHOW,

  /** Odmawia ukrycia, o które wnioskuje organizacja. */
  DECLINE_HIDE,

  /** Zrywa powiązanie, czyli je usuwa. */
  SEVER
}
