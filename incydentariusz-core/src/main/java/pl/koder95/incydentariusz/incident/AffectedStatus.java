package pl.koder95.incydentariusz.incident;

/** Stanowisko wskazanej organizacji wobec tego, że dotknął jej incydent. */
public enum AffectedStatus {
  /** Czeka na decyzję; widzi to tylko zespół incydentu i zarządcy wskazanej organizacji. */
  PENDING,

  /** Potwierdzone; widoczne razem ze szczegółami incydentu. */
  CONFIRMED,

  /** Odrzucone; niewidoczne publicznie. */
  REJECTED
}
