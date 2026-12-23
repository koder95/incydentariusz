package pl.koder95.incydentariusz.attachment;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import pl.koder95.incydentariusz.common.RuleViolationException;

/**
 * Dozwolone formaty załączników. O formacie decyduje zawartość, a rozszerzenie musi się zgadzać.
 */
public enum AttachmentFormat {
  PDF("application/pdf"),
  DOCX("application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
  XLSX("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
  ODT("application/vnd.oasis.opendocument.text"),
  ODS("application/vnd.oasis.opendocument.spreadsheet"),
  TXT("text/plain"),
  CSV("text/csv");

  /** Najwięcej bajtów czytanych z pliku wewnątrz archiwum (ochrona przed bombą ZIP). */
  private static final int ENTRY_LIMIT = 1024 * 1024;

  private final String mediaType;

  AttachmentFormat(String mediaType) {
    this.mediaType = mediaType;
  }

  public String mediaType() {
    return mediaType;
  }

  /** Rozszerzenie z kropką. */
  public String extension() {
    return "." + name().toLowerCase(Locale.ROOT);
  }

  /** Rozszerzenia dla pola wyboru pliku i komunikatów. */
  public static String extensions(String separator) {
    return Arrays.stream(values())
        .map(AttachmentFormat::extension)
        .collect(Collectors.joining(separator));
  }

  /**
   * Rozpoznaje format zapisanego pliku.
   *
   * @throws RuleViolationException gdy rozszerzenie jest niedozwolone albo zawartość mu nie
   *     odpowiada
   */
  static AttachmentFormat recognize(String fileName, Path file) throws IOException {
    String lower = fileName.toLowerCase(Locale.ROOT);
    AttachmentFormat format =
        Arrays.stream(values())
            .filter(f -> lower.endsWith(f.extension()))
            .findFirst()
            .orElseThrow(() ->
                new RuleViolationException(
                    "Niedozwolony format pliku. Dozwolone: " + extensions(", ") + "."));
    if (!format.matches(file)) {
      throw new RuleViolationException(
          "Zawartość pliku nie odpowiada rozszerzeniu "
              + format.extension()
              + ". Plik może być uszkodzony, zaszyfrowany albo mieć zmienioną nazwę.");
    }
    return format;
  }

  private boolean matches(Path file) throws IOException {
    return switch (this) {
      case PDF -> startsWith(file, "%PDF-");
      case DOCX -> isOfficeOpenXml(file, "word/document.xml");
      case XLSX -> isOfficeOpenXml(file, "xl/workbook.xml");
      case ODT, ODS -> isOpenDocument(file);
      case TXT, CSV -> isText(file);
    };
  }

  private static boolean startsWith(Path file, String signature) throws IOException {
    byte[] expected = signature.getBytes(StandardCharsets.US_ASCII);
    try (InputStream in = Files.newInputStream(file)) {
      return Arrays.equals(in.readNBytes(expected.length), expected);
    }
  }

  /** Dokumenty z makrami (DOCM, XLSM) mają inny typ głównej części, więc nie przechodzą. */
  private boolean isOfficeOpenXml(Path file, String mainPart) {
    try (ZipFile zip = new ZipFile(file.toFile())) {
      return zip.getEntry(mainPart) != null
          && read(zip, "[Content_Types].xml").contains(mediaType + ".main+xml");
    } catch (IOException e) {
      return false;
    }
  }

  private boolean isOpenDocument(Path file) {
    try (ZipFile zip = new ZipFile(file.toFile())) {
      return zip.getEntry("content.xml") != null && read(zip, "mimetype").equals(mediaType);
    } catch (IOException e) {
      return false;
    }
  }

  private static String read(ZipFile zip, String name) throws IOException {
    ZipEntry entry = zip.getEntry(name);
    if (entry == null) {
      return "";
    }
    try (InputStream in = zip.getInputStream(entry)) {
      return new String(in.readNBytes(ENTRY_LIMIT), StandardCharsets.UTF_8);
    }
  }

  /**
   * Tekst w dowolnym jednobajtowym kodowaniu albo UTF-8 (arkusze zapisują CSV także w
   * Windows-1250): bez znaków sterujących poza tabulatorem, końcami wierszy i stron.
   */
  private static boolean isText(Path file) throws IOException {
    if (startsWith(file, "%PDF-") || startsWith(file, "PK\u0003\u0004")) {
      return false;
    }
    try (InputStream in = Files.newInputStream(file)) {
      byte[] buffer = new byte[8192];
      for (int read = in.read(buffer); read >= 0; read = in.read(buffer)) {
        for (int i = 0; i < read; i++) {
          int b = buffer[i] & 0xFF;
          if (b < 0x20 && b != '\t' && b != '\n' && b != '\r' && b != '\f' || b == 0x7F) {
            return false;
          }
        }
      }
      return true;
    }
  }
}
