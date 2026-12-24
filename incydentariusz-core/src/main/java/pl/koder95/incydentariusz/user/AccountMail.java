package pl.koder95.incydentariusz.user;

/**
 * Wiadomość dotycząca bezpieczeństwa konta, wysyłana po zatwierdzeniu transakcji.
 *
 * @param email adresat
 * @param subject temat
 * @param text treść
 */
public record AccountMail(String email, String subject, String text) {

  /** Bez treści, bo może zawierać link dający dostęp do konta. */
  @Override
  public String toString() {
    return "AccountMail[" + subject + "]";
  }
}
