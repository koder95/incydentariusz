package pl.koder95.incydentariusz;

import java.security.SecureRandom;
import java.time.Instant;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;
import pl.koder95.incydentariusz.user.Role;

/** Pomocnicze dane testowe. Testy dzielą bazę, więc każdy używa własnych, losowych slugów. */
public final class TestData {

  private static final SecureRandom RANDOM = new SecureRandom();
  private static final String ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789";

  private TestData() {}

  /** Losowy slug organizacji lub grupy: litera i dziewięć liter lub cyfr. */
  public static String uniqueSlug() {
    StringBuilder slug = new StringBuilder().append((char) ('a' + RANDOM.nextInt(26)));
    for (int i = 0; i < 9; i++) {
      slug.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
    }
    return slug.toString();
  }

  /** Zapisuje nowe konto z losowym adresem e-mail. */
  public static AppUser user(AppUserRepository users, Role role) {
    return users.save(
        new AppUser(uniqueSlug() + "@example.test", "Użytkownik testowy", role, Instant.now()));
  }
}
