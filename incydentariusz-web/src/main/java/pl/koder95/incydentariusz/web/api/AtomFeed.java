package pl.koder95.incydentariusz.web.api;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;

/** Zapis kanału Atom (RFC 4287). Teksty escapuje {@link XMLStreamWriter}. */
final class AtomFeed {

  private static final String NAMESPACE = "http://www.w3.org/2005/Atom";

  private AtomFeed() {}

  /**
   * Buduje kanał.
   *
   * @param self pełny adres kanału razem z filtrami; jest też jego identyfikatorem
   * @param page pełny adres tej samej listy na stronie
   * @param entries incydenty od ostatnio zmienionych
   */
  static byte[] write(String self, String page, List<PublicIncidents.Summary> entries) {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try {
      XMLStreamWriter xml =
          XMLOutputFactory.newFactory().createXMLStreamWriter(out, StandardCharsets.UTF_8.name());
      xml.writeStartDocument(StandardCharsets.UTF_8.name(), "1.0");
      xml.writeStartElement("feed");
      xml.writeDefaultNamespace(NAMESPACE);
      xml.writeAttribute("xml:lang", "pl");
      text(xml, "id", self);
      text(xml, "title", "Incydentariusz: incydenty bezpieczeństwa");
      Instant updated = entries.isEmpty() ? Instant.EPOCH : entries.getFirst().updatedAt();
      text(xml, "updated", updated.toString());
      link(xml, "self", "application/atom+xml", self);
      link(xml, "alternate", "text/html", page);
      for (PublicIncidents.Summary entry : entries) {
        entry(xml, entry);
      }
      xml.writeEndElement();
      xml.writeEndDocument();
      xml.close();
    } catch (XMLStreamException e) {
      throw new IllegalStateException("Nie udało się zapisać kanału Atom.", e);
    }
    return out.toByteArray();
  }

  private static void entry(XMLStreamWriter xml, PublicIncidents.Summary i)
      throws XMLStreamException {
    xml.writeStartElement("entry");
    text(xml, "id", i.url());
    text(xml, "title", "[" + i.severity().label() + "] " + i.title());
    text(xml, "updated", i.updatedAt().toString());
    if (i.publishedAt() != null) {
      text(xml, "published", i.publishedAt().toString());
    }
    link(xml, "alternate", "text/html", i.url());
    xml.writeStartElement("author");
    text(xml, "name", i.organization().name());
    xml.writeEndElement();
    category(xml, i.severity().name(), i.severity().label());
    category(xml, i.status().name(), i.status().label());
    text(
        xml,
        "summary",
        i.id() + " · " + i.status().label() + (i.summary() == null ? "" : "\n\n" + i.summary()));
    xml.writeEndElement();
  }

  private static void text(XMLStreamWriter xml, String name, String value)
      throws XMLStreamException {
    xml.writeStartElement(name);
    xml.writeCharacters(clean(value));
    xml.writeEndElement();
  }

  private static void link(XMLStreamWriter xml, String rel, String type, String href)
      throws XMLStreamException {
    xml.writeEmptyElement("link");
    xml.writeAttribute("rel", rel);
    xml.writeAttribute("type", type);
    xml.writeAttribute("href", href);
  }

  private static void category(XMLStreamWriter xml, String term, String label)
      throws XMLStreamException {
    xml.writeEmptyElement("category");
    xml.writeAttribute("term", term);
    xml.writeAttribute("label", label);
  }

  /** Usuwa znaki niedozwolone w XML 1.0; jeden taki znak w tytule zepsułby cały kanał. */
  private static String clean(String text) {
    return text.codePoints()
        .filter(c ->
            c == '\t'
                || c == '\n'
                || c == '\r'
                || c >= 0x20 && c <= 0xD7FF
                || c >= 0xE000 && c <= 0xFFFD
                || c >= 0x10000)
        .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
        .toString();
  }
}
