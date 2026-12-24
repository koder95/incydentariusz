package pl.koder95.incydentariusz.common;

/**
 * Okresy przechowywania danych (R-LAW-5). Z tych samych stałych korzysta codzienne usuwanie i tekst
 * polityki prywatności, więc nie mogą się rozjechać.
 */
public final class Retention {

  /** Dni, po których znika konto bez potwierdzonego adresu. */
  public static final int UNCONFIRMED_ACCOUNT_DAYS = 7;

  /** Dni od wygaśnięcia, po których znika jednorazowy link. */
  public static final int EXPIRED_LINK_DAYS = 1;

  /** Dni, po których znikają z kolejki wysłane i nieudane e-maile. */
  public static final int EMAIL_DAYS = 30;

  /** Miesiące, po których znika powiadomienie w aplikacji. */
  public static final int NOTIFICATION_MONTHS = 12;

  /** Lata od decyzji, po których znika zgłoszenie treści. */
  public static final int CONTENT_REPORT_YEARS = 3;

  private Retention() {}
}
