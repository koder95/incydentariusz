package pl.koder95.incydentariusz.attachment;

import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import pl.koder95.incydentariusz.common.RuleViolationException;

/**
 * Pliki załączników w katalogu na wolumenie. Nazwa na dysku jest losowa, więc nazwa podana przez
 * użytkownika nigdy nie staje się ścieżką.
 */
@Component
class AttachmentStorage {

  /** Zapisany plik: losowa nazwa, rozmiar i skrót. */
  record Stored(String name, long size, String sha256) {}

  private static final Logger log = LoggerFactory.getLogger(AttachmentStorage.class);
  private static final Pattern NAME = Pattern.compile("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}");

  private final Path directory;

  /** Brak możliwości zapisu zatrzymuje start: lepiej teraz niż przy pierwszym załączniku. */
  AttachmentStorage(AttachmentProperties properties) {
    this.directory = Path.of(properties.dir()).toAbsolutePath().normalize();
    try {
      Files.createDirectories(directory);
      Files.delete(Files.createTempFile(directory, "zapis", ".tmp"));
    } catch (IOException e) {
      throw new IllegalStateException(
          "Nie można zapisywać załączników w katalogu "
              + directory
              + ". Sprawdź INCYDENTARIUSZ_ATTACHMENTS_DIR i prawa zapisu do wolumenu.",
          e);
    }
  }

  /**
   * Zapisuje plik. Przy błędzie nic nie zostaje na dysku.
   *
   * @throws RuleViolationException gdy plik jest pusty albo większy niż {@code limit}
   */
  Stored save(InputStream content, long limit) {
    String name = UUID.randomUUID().toString();
    Path file = path(name);
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      long size = 0;
      try (FileOutputStream out = new FileOutputStream(file.toFile())) {
        byte[] buffer = new byte[8192];
        for (int read = content.read(buffer); read >= 0; read = content.read(buffer)) {
          size += read;
          if (size > limit) {
            throw new RuleViolationException(
                "Plik jest za duży. Limit to " + limit / (1024 * 1024) + " MB.");
          }
          digest.update(buffer, 0, read);
          out.write(buffer, 0, read);
        }
        // Wpis w bazie powstaje zaraz potem, więc plik musi już naprawdę być na dysku.
        out.getFD().sync();
      }
      if (size == 0) {
        throw new RuleViolationException("Plik jest pusty.");
      }
      return new Stored(name, size, HexFormat.of().formatHex(digest.digest()));
    } catch (IOException e) {
      delete(name);
      throw new UncheckedIOException("Nie udało się zapisać załącznika.", e);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    } catch (RuntimeException e) {
      delete(name);
      throw e;
    }
  }

  Path path(String name) {
    if (!NAME.matcher(name).matches()) {
      throw new IllegalArgumentException("Niepoprawna nazwa pliku na wolumenie.");
    }
    return directory.resolve(name);
  }

  /** Usuwa plik. Nieudane usunięcie ponowi sprzątanie, bo plik nie ma już wpisu w bazie. */
  void delete(String name) {
    try {
      Files.deleteIfExists(path(name));
    } catch (IOException e) {
      log.warn("Nie udało się usunąć pliku załącznika {}.", name, e);
    }
  }

  /** Nazwy załączników na dysku zmienionych przed podaną chwilą; obce pliki są pomijane. */
  List<String> namesOlderThan(Instant moment) {
    try (Stream<Path> files = Files.list(directory)) {
      return files
          .filter(f -> NAME.matcher(f.getFileName().toString()).matches())
          .filter(f -> isOlder(f, moment))
          .map(f -> f.getFileName().toString())
          .toList();
    } catch (IOException e) {
      throw new UncheckedIOException("Nie udało się odczytać katalogu załączników.", e);
    }
  }

  private static boolean isOlder(Path file, Instant moment) {
    try {
      return Files.getLastModifiedTime(file).toInstant().isBefore(moment);
    } catch (IOException e) {
      // Plik zniknął w międzyczasie.
      return false;
    }
  }
}
