package pl.koder95.incydentariusz.incident;

/**
 * Rodzaj danych, których dotyczy wyciek (R-INC-13). Nazwy stałych są w bazie, historii i wymianie z
 * centralą, więc nie wolno ich zmieniać.
 */
public enum LeakedData {
  IDENTITY("Dane identyfikacyjne", "imię, nazwisko, data urodzenia"),
  NATIONAL_ID("PESEL i dokumenty", "numery i skany dokumentów"),
  CONTACT("Dane kontaktowe", "adres, e-mail, telefon"),
  CREDENTIALS("Loginy i hasła", "także skróty haseł"),
  KEYS("Klucze i tokeny", "klucze API, sesje, certyfikaty"),
  PAYMENT_CARD("Karty płatnicze", "numer, data ważności, kod"),
  FINANCIAL("Dane finansowe", "rachunki, płace, transakcje"),
  HEALTH("Dane o zdrowiu", "wyniki, leczenie, recepty"),
  BIOMETRIC("Dane biometryczne i genetyczne", "odcisk palca, wizerunek do rozpoznawania"),
  SENSITIVE("Inne dane szczególnej kategorii", "np. wyznanie, poglądy, orientacja"),
  CRIMINAL("Wyroki i naruszenia prawa", "karalność, postępowania"),
  CHILDREN("Dane dzieci", "osoby niepełnoletnie"),
  EMPLOYMENT("Dane kadrowe", "umowy, oceny, nieobecności"),
  LOCATION("Lokalizacja i aktywność", "położenie, historia użycia"),
  COMMUNICATION("Korespondencja", "e-maile, czaty, nagrania"),
  TECHNICAL("Dane techniczne", "logi, adresy IP, konfiguracja"),
  SOURCE_CODE("Kod źródłowy", "repozytoria, skrypty"),
  TRADE_SECRET("Tajemnica przedsiębiorstwa", "umowy, oferty, plany"),
  OTHER("Inne dane", "opisz je niżej");

  private final String label;
  private final String hint;

  LeakedData(String label, String hint) {
    this.label = label;
    this.hint = hint;
  }

  public String label() {
    return label;
  }

  /** Przykłady do formularza. */
  public String hint() {
    return hint;
  }
}
