package pl.koder95.incydentariusz.federation;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Base64;
import java.util.Set;
import java.util.function.Function;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Narzędzie właściciela do kluczy centrali, uruchamiane bez sieci: {@code java -jar
 * incydentariusz.jar central-keys …}. Nie uruchamia aplikacji, nie łączy się z bazą i używa tylko
 * JDK.
 */
public final class CentralKeyTool {

  /** Pierwszy argument programu, który uruchamia narzędzie zamiast serwisu. */
  public static final String COMMAND = "central-keys";

  static final int DEFAULT_DAYS = 90;
  static final int MAX_DAYS = 398;
  static final int MIN_PASSWORD = 12;

  private static final int SALT_LENGTH = 16;
  private static final int IV_LENGTH = 12;
  private static final int ITERATIONS = 600_000;
  private static final String HEADER = "-----BEGIN INCYDENTARIUSZ ROOT KEY-----";
  private static final String FOOTER = "-----END INCYDENTARIUSZ ROOT KEY-----";

  private static final String USAGE =
      """
      Użycie:
        central-keys root <katalog>
            Tworzy klucz główny: root-private.key (zaszyfrowany hasłem) i root-public.txt.
        central-keys issue <root-private.key> <katalog> [dni]
            Tworzy klucz roboczy z upoważnieniem na podaną liczbę dni (domyślnie 90, najwyżej 398).
            Unieważnia wszystkie wcześniejsze.
      """;

  private final PrintStream out;
  private final Function<String, char[]> passwords;
  private final Clock clock;
  private final CentralRootKey embedded;

  CentralKeyTool(
      PrintStream out, Function<String, char[]> passwords, Clock clock, CentralRootKey embedded) {
    this.out = out;
    this.passwords = passwords;
    this.clock = clock;
    this.embedded = embedded;
  }

  /**
   * Uruchamia narzędzie w terminalu.
   *
   * @param args argumenty programu razem z {@link #COMMAND}
   * @return kod wyjścia
   */
  public static int main(String[] args) {
    java.io.Console console = System.console();
    if (console == null) {
      // Hasło podane argumentem albo potokiem zostałoby w historii poleceń.
      System.err.println("Uruchom narzędzie w terminalu: hasło trzeba wpisać z klawiatury.");
      return 2;
    }
    return new CentralKeyTool(
            System.out,
            prompt -> console.readPassword("%s: ", prompt),
            Clock.systemUTC(),
            CentralRootKey.embedded())
        .run(Arrays.copyOfRange(args, 1, args.length));
  }

  int run(String... args) {
    try {
      if (args.length == 2 && "root".equals(args[0])) {
        root(Path.of(args[1]));
        return 0;
      }
      if ((args.length == 3 || args.length == 4) && "issue".equals(args[0])) {
        issue(Path.of(args[1]), Path.of(args[2]), args.length == 4 ? args[3] : null);
        return 0;
      }
      out.print(USAGE);
      return 2;
    } catch (FileAlreadyExistsException e) {
      out.println("Plik już istnieje i nie został zmieniony: " + e.getFile());
    } catch (NoSuchFileException e) {
      out.println("Nie ma takiego pliku ani katalogu: " + e.getFile());
    } catch (IOException e) {
      out.println("Błąd pliku: " + e.getMessage());
    } catch (IllegalArgumentException e) {
      out.println(e.getMessage());
    } catch (GeneralSecurityException e) {
      out.println("Złe hasło albo uszkodzony plik klucza głównego.");
    }
    return 1;
  }

  private void root(Path directory) throws IOException, GeneralSecurityException {
    Path privateFile = directory.resolve("root-private.key");
    Path publicFile = directory.resolve("root-public.txt");
    for (Path file : new Path[] {privateFile, publicFile}) {
      if (Files.exists(file)) {
        throw new FileAlreadyExistsException(file.toString());
      }
    }
    char[] password = password("Hasło do klucza głównego (co najmniej 12 znaków)");
    if (password.length < MIN_PASSWORD) {
      throw new IllegalArgumentException("Hasło musi mieć co najmniej 12 znaków.");
    }
    if (!Arrays.equals(password, password("Powtórz hasło"))) {
      throw new IllegalArgumentException("Hasła są różne.");
    }
    KeyPair pair = CentralKeys.generate();
    writeSecret(privateFile, encrypt(pair.getPrivate(), password));
    Files.writeString(
        publicFile, CentralKeys.encode(pair.getPublic()) + "\n", StandardOpenOption.CREATE_NEW);
    out.println("Klucz główny, prywatny: " + privateFile);
    out.println("  Przechowuj go poza siecią i zrób kopię. Nikomu go nie wysyłaj.");
    out.println("Klucz główny, publiczny: " + publicFile);
    out.println("  Tę wartość trzeba wbudować w aplikację (CentralRootKey.EMBEDDED):");
    out.println("  " + CentralKeys.encode(pair.getPublic()));
  }

  private void issue(Path rootFile, Path directory, String daysText)
      throws IOException, GeneralSecurityException {
    int days = days(daysText);
    String encrypted = Files.readString(rootFile);
    Instant now = clock.instant();
    Path file = directory.resolve("central-" + LocalDate.ofInstant(now, ZoneOffset.UTC) + ".env");
    if (Files.exists(file)) {
      throw new FileAlreadyExistsException(file.toString());
    }
    PrivateKey root = decrypt(encrypted, password("Hasło do klucza głównego"));
    KeyPair working = CentralKeys.generate();
    Instant validUntil = now.plus(Duration.ofDays(days));
    String authorization = CentralAuthorization.issue(root, working.getPublic(), now, validUntil);
    writeSecret(
        file,
        "INCYDENTARIUSZ_CENTRAL_KEY="
            + CentralKeys.encode(working.getPrivate())
            + "\nINCYDENTARIUSZ_CENTRAL_AUTHORIZATION="
            + authorization
            + "\n");
    out.println("Klucz roboczy i upoważnienie: " + file);
    out.println("  Dodaj obie zmienne do środowiska serwera centrali i uruchom ją ponownie.");
    out.println("  Plik zawiera sekret: usuń go po przeniesieniu.");
    out.println("  Ważne do: " + validUntil);
    warnAboutRoot(authorization);
  }

  /** Upoważnienie od innego klucza niż wbudowany nie uruchomi centrali; lepiej wiedzieć od razu. */
  private void warnAboutRoot(String authorization) {
    try {
      new CentralTrust(embedded, clock).check(authorization, null);
    } catch (UntrustedCentralException e) {
      out.println("UWAGA: ta wersja aplikacji nie przyjmie tego upoważnienia. " + e.getMessage());
    }
  }

  private static int days(String text) {
    try {
      int days = text == null ? DEFAULT_DAYS : Integer.parseInt(text);
      if (days >= 1 && days <= MAX_DAYS) {
        return days;
      }
    } catch (NumberFormatException e) {
      // Komunikat wspólny z liczbą spoza zakresu.
    }
    throw new IllegalArgumentException("Liczba dni musi być od 1 do " + MAX_DAYS + ".");
  }

  private char[] password(String prompt) {
    char[] password = passwords.apply(prompt);
    if (password == null) {
      throw new IllegalArgumentException("Nie podano hasła.");
    }
    // Terminal bez UTF-8 zamienia polskie znaki na zastępczy: klucza nie dałoby się otworzyć gdzie
    // indziej, a hasło byłoby słabsze, niż się wydaje.
    if (new String(password).indexOf('\uFFFD') >= 0) {
      throw new IllegalArgumentException(
          "Terminal nie obsługuje znaków z tego hasła. Włącz w nim UTF-8 albo użyj znaków ASCII.");
    }
    return password;
  }

  /** Zapisuje nowy plik z prawami tylko dla właściciela, gdy system plików je obsługuje. */
  private static void writeSecret(Path file, String content) throws IOException {
    FileAttribute<?>[] attributes =
        Files.getFileStore(file.toAbsolutePath().getParent()).supportsFileAttributeView("posix")
            ? new FileAttribute<?>[] {
              PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))
            }
            : new FileAttribute<?>[0];
    try (var channel =
        Files.newByteChannel(
            file, Set.of(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE), attributes)) {
      var bytes = java.nio.ByteBuffer.wrap(content.getBytes(StandardCharsets.UTF_8));
      while (bytes.hasRemaining()) {
        channel.write(bytes);
      }
    }
  }

  /** Szyfruje klucz hasłem: PBKDF2 i AES-256-GCM. Zapis to sól, wektor początkowy i szyfrogram. */
  private static String encrypt(PrivateKey key, char[] password) throws GeneralSecurityException {
    byte[] header = new byte[SALT_LENGTH + IV_LENGTH];
    new SecureRandom().nextBytes(header);
    byte[] encrypted = cipher(Cipher.ENCRYPT_MODE, header, password).doFinal(key.getEncoded());
    byte[] content = Arrays.copyOf(header, header.length + encrypted.length);
    System.arraycopy(encrypted, 0, content, header.length, encrypted.length);
    String body = Base64.getMimeEncoder(64, new byte[] {'\n'}).encodeToString(content);
    return HEADER + "\n" + body + "\n" + FOOTER + "\n";
  }

  private static PrivateKey decrypt(String text, char[] password) throws GeneralSecurityException {
    String body = text.strip();
    if (!body.startsWith(HEADER) || !body.endsWith(FOOTER)) {
      throw new IllegalArgumentException("To nie jest plik klucza głównego.");
    }
    byte[] content;
    try {
      content =
          Base64.getMimeDecoder()
              .decode(body.substring(HEADER.length(), body.length() - FOOTER.length()));
    } catch (IllegalArgumentException e) {
      throw new GeneralSecurityException("Uszkodzony plik.");
    }
    int start = SALT_LENGTH + IV_LENGTH;
    if (content.length <= start) {
      throw new GeneralSecurityException("Uszkodzony plik.");
    }
    return CentralKeys.privateKey(
        cipher(Cipher.DECRYPT_MODE, content, password)
            .doFinal(content, start, content.length - start));
  }

  private static Cipher cipher(int mode, byte[] header, char[] password)
      throws GeneralSecurityException {
    byte[] secret =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(
                new PBEKeySpec(password, Arrays.copyOf(header, SALT_LENGTH), ITERATIONS, 256))
            .getEncoded();
    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(
        mode,
        new SecretKeySpec(secret, "AES"),
        new GCMParameterSpec(128, header, SALT_LENGTH, IV_LENGTH));
    return cipher;
  }
}
