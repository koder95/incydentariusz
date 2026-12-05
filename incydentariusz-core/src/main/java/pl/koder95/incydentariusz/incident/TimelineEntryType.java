package pl.koder95.incydentariusz.incident;

/** Typ wpisu osi czasu, wg faz obsługi incydentu z NIST SP 800-61. */
public enum TimelineEntryType {
  DETECTION,
  ANALYSIS,
  CONTAINMENT,
  ERADICATION,
  RECOVERY,
  NOTE
}
