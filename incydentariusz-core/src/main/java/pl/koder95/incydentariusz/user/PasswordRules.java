package pl.koder95.incydentariusz.user;

import java.nio.charset.StandardCharsets;

/** Wymagania wobec haseł kont. */
public final class PasswordRules {

  public static final int MIN_LENGTH = 12;

  /** Ograniczenie algorytmu bcrypt. */
  public static final int MAX_BYTES = 72;

  /** Opis wymagań do pokazania użytkownikowi. */
  public static final String DESCRIPTION =
      "Hasło musi mieć co najmniej %d znaków i najwyżej %d bajty.".formatted(MIN_LENGTH, MAX_BYTES);

  private PasswordRules() {}

  /** Czy hasło spełnia wymagania. */
  public static boolean isAcceptable(String password) {
    return password != null
        && password.length() >= MIN_LENGTH
        && password.getBytes(StandardCharsets.UTF_8).length <= MAX_BYTES;
  }
}
