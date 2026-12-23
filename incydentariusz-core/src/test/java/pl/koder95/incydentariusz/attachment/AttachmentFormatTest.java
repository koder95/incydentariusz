package pl.koder95.incydentariusz.attachment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import pl.koder95.incydentariusz.common.RuleViolationException;

class AttachmentFormatTest {

  private static final String DOCX_PART = "word/document.xml";
  private static final String DOCX_TYPE = AttachmentFormat.DOCX.mediaType() + ".main+xml";
  private static final String XLSX_PART = "xl/workbook.xml";
  private static final String XLSX_TYPE = AttachmentFormat.XLSX.mediaType() + ".main+xml";

  @TempDir Path directory;

  @Test
  void recognizesAllowedFormatsByContent() throws IOException {
    accepts("Raport.PDF", AttachmentFiles.pdf(), AttachmentFormat.PDF);
    accepts("a.docx", AttachmentFiles.ooxml(DOCX_PART, DOCX_TYPE), AttachmentFormat.DOCX);
    accepts("a.xlsx", AttachmentFiles.ooxml(XLSX_PART, XLSX_TYPE), AttachmentFormat.XLSX);
    accepts("a.odt", AttachmentFiles.openDocument(AttachmentFormat.ODT), AttachmentFormat.ODT);
    accepts("a.ods", AttachmentFiles.openDocument(AttachmentFormat.ODS), AttachmentFormat.ODS);
    accepts("a.txt", "zażółć\r\n\tgęślą".getBytes(StandardCharsets.UTF_8), AttachmentFormat.TXT);
    accepts(
        "a.csv",
        "imię;miasto\nŁucja;Łódź".getBytes(Charset.forName("windows-1250")),
        AttachmentFormat.CSV);
  }

  @Test
  void rejectsOtherFormatsAndMismatchedContent() throws IOException {
    for (String name :
        new String[] {"a.exe", "a.html", "a.svg", "a.zip", "a.docm", "pdf", "a.pdf.js"}) {
      rejects(name, AttachmentFiles.pdf(), "Dozwolone: .pdf");
    }
    rejects("a.pdf", "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8), ".pdf");
    rejects("a.txt", AttachmentFiles.pdf(), ".txt");
    rejects("a.csv", new byte[] {'a', 0, 'b'}, ".csv");
    byte[] docx = AttachmentFiles.ooxml(DOCX_PART, DOCX_TYPE);
    rejects("a.txt", docx, ".txt");
    rejects("a.xlsx", docx, ".xlsx");
    rejects("a.odt", docx, ".odt");
    rejects("a.ods", AttachmentFiles.openDocument(AttachmentFormat.ODT), ".ods");
    rejects("a.docx", AttachmentFiles.zip("plik.txt", "x"), ".docx");
    rejects("a.docx", new byte[] {'P', 'K', 3, 4, 0}, ".docx");
    // Dokument z makrami pod zmienioną nazwą.
    rejects(
        "a.docx",
        AttachmentFiles.ooxml(DOCX_PART, "application/vnd.ms-word.document.macroEnabled.main+xml"),
        ".docx");
  }

  @Test
  void cleansFileNames() {
    assertThat(AttachmentService.cleanName("C:\\Users\\x\\raport.pdf")).isEqualTo("raport.pdf");
    assertThat(AttachmentService.cleanName("../../etc/a.txt")).isEqualTo("a.txt");
    assertThat(AttachmentService.cleanName("a\r\nb\u202Efdp.txt")).isEqualTo("abfdp.txt");
    assertThat(AttachmentService.cleanName("z\u0307o\u0301.txt")).isEqualTo("żó.txt");
    for (String bad : new String[] {null, "", "a/", " \u0000", "x".repeat(201)}) {
      assertThatThrownBy(() -> AttachmentService.cleanName(bad))
          .isInstanceOf(RuleViolationException.class);
    }
  }

  @Test
  void storageNeedsWritableDirectoryAndOwnNames() throws IOException {
    Path file = Files.createFile(directory.resolve("plik"));
    assertThatThrownBy(() -> new AttachmentStorage(new AttachmentProperties(file.toString())))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("INCYDENTARIUSZ_ATTACHMENTS_DIR");
    AttachmentStorage storage =
        new AttachmentStorage(new AttachmentProperties(directory.resolve("nowy").toString()));
    assertThatIllegalArgumentException().isThrownBy(() -> storage.path("../plik"));
    assertThat(directory.resolve("nowy")).isEmptyDirectory();
  }

  private void accepts(String name, byte[] content, AttachmentFormat expected) throws IOException {
    assertThat(AttachmentFormat.recognize(name, write(content))).isEqualTo(expected);
  }

  private void rejects(String name, byte[] content, String message) throws IOException {
    Path file = write(content);
    assertThatThrownBy(() -> AttachmentFormat.recognize(name, file))
        .as(name)
        .isInstanceOf(RuleViolationException.class)
        .hasMessageContaining(message);
  }

  private Path write(byte[] content) throws IOException {
    return Files.write(directory.resolve("tresc"), content);
  }
}
