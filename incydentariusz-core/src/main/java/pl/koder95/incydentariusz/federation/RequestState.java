package pl.koder95.incydentariusz.federation;

/** Stan żądania utworzenia incydentu w centrali. Nazwy są w bazie. */
public enum RequestState {
  /** Czeka na informatora. */
  WAITING,
  /** Informator utworzył szkic i nadał mu numer. */
  ACCEPTED,
  /** Informator odmówił albo przestał prowadzić organizację. */
  REFUSED
}
