package pl.koder95.incydentariusz.moderation;

/** Powód zgłoszenia treści. */
public enum ReportReason {
  PERSONAL_DATA("Moje albo cudze dane osobowe"),
  SECRETS("Hasła, klucze albo dane z wycieku"),
  FALSE_OR_DEFAMATORY("Nieprawda albo naruszenie dóbr osobistych"),
  IMPERSONATION("Podszywanie się pod osobę albo organizację"),
  COPYRIGHT("Naruszenie praw autorskich lub innych praw"),
  MALWARE("Złośliwe oprogramowanie albo instrukcja ataku"),
  CHILD_ABUSE("Seksualne wykorzystywanie dziecka"),
  OTHER("Inna treść bezprawna albo sprzeczna z regulaminem");

  private final String label;

  ReportReason(String label) {
    this.label = label;
  }

  public String label() {
    return label;
  }

  /** Tylko takie zgłoszenie można złożyć bez podpisu i adresu (art. 16 ust. 2 lit. c DSA). */
  public boolean allowsAnonymous() {
    return this == CHILD_ABUSE;
  }
}
