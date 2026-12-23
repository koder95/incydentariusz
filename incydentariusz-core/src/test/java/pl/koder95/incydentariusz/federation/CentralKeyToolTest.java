package pl.koder95.incydentariusz.federation;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CentralKeyToolTest {

  private static final String PASSWORD = "długie-hasło-testowe";
  private static final Clock CLOCK =
      Clock.fixed(Instant.parse("2027-01-10T12:00:00Z"), ZoneOffset.UTC);

  @TempDir Path directory;

  private final ByteArrayOutputStream output = new ByteArrayOutputStream();

  @Test
  void createsRootKeyAndAuthorizationAcceptedByTheApplication() throws IOException {
    assertThat(run(List.of(PASSWORD, PASSWORD), "root", directory.toString())).isZero();
    Path rootFile = directory.resolve("root-private.key");
    assertThat(rootFile).content().startsWith("-----BEGIN INCYDENTARIUSZ ROOT KEY-----");
    assertPrivate(rootFile);
    CentralRootKey root =
        new CentralRootKey(
            CentralKeys.publicKey(Files.readString(directory.resolve("root-public.txt"))));

    assertThat(run(List.of(PASSWORD), "issue", rootFile.toString(), directory.toString(), "30"))
        .isZero();
    // Aplikacja z testu nie ma tego klucza głównego, więc narzędzie ostrzega.
    assertThat(printed()).contains("2027-02-09T12:00:00Z", "UWAGA");
    Path env = directory.resolve("central-2027-01-10.env");
    assertPrivate(env);
    List<String> lines = Files.readAllLines(env);
    String key = value(lines.get(0), "INCYDENTARIUSZ_CENTRAL_KEY=");
    assertThat(printed()).doesNotContain(key);
    CentralTrust trust = new CentralTrust(root, CLOCK);
    CentralAuthorization authorization =
        trust.check(value(lines.get(1), "INCYDENTARIUSZ_CENTRAL_AUTHORIZATION="), null);
    byte[] data = {1, 2};
    trust.verify(
        authorization,
        data,
        CentralKeys.encode(
            CentralKeys.sign(CentralKeys.privateKey(key), CentralTrust.MESSAGE, data)));
  }

  @Test
  void neverOverwritesKeysAndRejectsBadInput() throws IOException {
    String dir = directory.toString();
    assertThat(run(List.of("krotkie", "krotkie"), "root", dir)).isEqualTo(1);
    assertThat(run(List.of(PASSWORD, PASSWORD + "x"), "root", dir)).isEqualTo(1);
    String garbled = PASSWORD.replace("ł", "\uFFFD");
    assertThat(run(List.of(garbled, garbled), "root", dir)).isEqualTo(1);
    assertThat(directory).isEmptyDirectory();

    run(List.of(PASSWORD, PASSWORD), "root", dir);
    Path rootFile = directory.resolve("root-private.key");
    String before = Files.readString(rootFile);
    assertThat(run(List.of(PASSWORD, PASSWORD), "root", dir)).isEqualTo(1);
    assertThat(rootFile).content().isEqualTo(before);

    assertThat(run(List.of("inne-haslo-testowe"), "issue", rootFile.toString(), dir)).isEqualTo(1);
    assertThat(printed()).contains("Złe hasło");
    Path damaged = directory.resolve("damaged.key");
    Files.writeString(damaged, before.replaceFirst("\n[^-]{8}", "\nAAAAAAAA"));
    assertThat(run(List.of(PASSWORD), "issue", damaged.toString(), dir)).isEqualTo(1);
    Files.writeString(damaged, "bzdura");
    assertThat(run(List.of(PASSWORD), "issue", damaged.toString(), dir)).isEqualTo(1);
    for (String days : List.of("0", "399", "x")) {
      assertThat(run(List.of(PASSWORD), "issue", rootFile.toString(), dir, days)).isEqualTo(1);
    }
    assertThat(directory.resolve("central-2027-01-10.env")).doesNotExist();
    assertThat(run(List.of(), "bzdura")).isEqualTo(2);
  }

  private int run(List<String> passwords, String... args) {
    Deque<String> answers = new ArrayDeque<>(passwords);
    return new CentralKeyTool(
            new PrintStream(output, true, StandardCharsets.UTF_8),
            prompt -> answers.isEmpty() ? null : answers.pop().toCharArray(),
            CLOCK,
            new CentralRootKey(null))
        .run(args);
  }

  private String printed() {
    return output.toString(StandardCharsets.UTF_8);
  }

  private static String value(String line, String name) {
    assertThat(line).startsWith(name);
    return line.substring(name.length());
  }

  private static void assertPrivate(Path file) throws IOException {
    if (Files.getFileStore(file).supportsFileAttributeView("posix")) {
      assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(file)))
          .isEqualTo("rw-------");
    }
  }
}
