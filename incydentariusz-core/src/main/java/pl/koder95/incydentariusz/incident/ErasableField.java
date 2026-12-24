package pl.koder95.incydentariusz.incident;

/** Pole tekstowe incydentu, z którego administracja może usunąć treść razem z historią zmian. */
public enum ErasableField {
  TITLE("Tytuł", RevisionField.TITLE),
  SUMMARY("Streszczenie", RevisionField.SUMMARY),
  DESCRIPTION("Opis", RevisionField.DESCRIPTION),
  IMPACT("Wpływ", RevisionField.IMPACT),
  ROOT_CAUSE("Przyczyna źródłowa", RevisionField.ROOT_CAUSE),
  RECOMMENDATIONS("Rekomendacje", RevisionField.RECOMMENDATIONS),
  LEAKED_DATA_NOTE("Uściślenie rodzaju danych", RevisionField.LEAKED_DATA);

  /** Tytuł jest wymagany, więc zamiast pustego zostaje ten napis. */
  static final String ERASED_TITLE = "[treść usunięta]";

  private final String label;
  private final RevisionField revisionField;

  ErasableField(String label, RevisionField revisionField) {
    this.label = label;
    this.revisionField = revisionField;
  }

  public String label() {
    return label;
  }

  RevisionField revisionField() {
    return revisionField;
  }
}
