package pl.koder95.incydentariusz.incident;

/** Pole treści incydentu, którego zmianę zapisuje historia. */
public enum RevisionField {
  TITLE,
  SUMMARY,
  SEVERITY,
  STATUS,
  PROJECT,
  AFFECTED,
  CATEGORIES,
  LEAKED_DATA,
  DETECTED_AT,
  OCCURRED_AT,
  DESCRIPTION,
  IMPACT,
  ROOT_CAUSE,
  RECOMMENDATIONS,

  /** Ukrycie albo odsłonięcie szczegółów; widoczne tylko dla zespołu. */
  VISIBILITY
}
