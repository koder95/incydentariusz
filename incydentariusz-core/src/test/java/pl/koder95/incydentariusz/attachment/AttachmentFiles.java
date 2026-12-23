package pl.koder95.incydentariusz.attachment;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Najmniejsze pliki rozpoznawane jako dany format. */
final class AttachmentFiles {

  private AttachmentFiles() {}

  static byte[] pdf() {
    return "%PDF-1.7\n".getBytes(StandardCharsets.US_ASCII);
  }

  static byte[] ooxml(String mainPart, String mainType) throws IOException {
    return zip(
        "[Content_Types].xml",
        "<Types><Override PartName=\"/"
            + mainPart
            + "\" ContentType=\""
            + mainType
            + "\"/></Types>",
        mainPart,
        "<x/>");
  }

  static byte[] openDocument(AttachmentFormat format) throws IOException {
    return zip("mimetype", format.mediaType(), "content.xml", "<x/>");
  }

  static byte[] zip(String... namesAndContents) throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
      for (int i = 0; i < namesAndContents.length; i += 2) {
        zip.putNextEntry(new ZipEntry(namesAndContents[i]));
        zip.write(namesAndContents[i + 1].getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
      }
    }
    return bytes.toByteArray();
  }
}
