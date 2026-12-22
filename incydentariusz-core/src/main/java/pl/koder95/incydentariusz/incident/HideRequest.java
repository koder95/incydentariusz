package pl.koder95.incydentariusz.incident;

/** Wniosek wskazanej organizacji o ukrycie powiązania. */
public enum HideRequest {
  /** Nie ma wniosku. */
  NONE,

  /** Czeka na decyzję centrali. */
  PENDING,

  /** Centrala odmówiła; organizacja może złożyć nowy wniosek. */
  DECLINED
}
