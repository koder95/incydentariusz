package pl.koder95.incydentariusz.web.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.List;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.web.api.PublicIncidents.Named;
import pl.koder95.incydentariusz.web.api.PublicIncidents.Summary;

class AtomFeedTest {

  private static final Instant UPDATED = Instant.parse("2026-12-01T10:00:00Z");

  @Test
  void escapesMarkupAndDropsCharactersForbiddenInXml() throws Exception {
    Document feed =
        parse(List.of(entry("<b>A & B</b>\u0001\uD83D\uDD12", "]]><script>x</script>")));
    assertThat(text(feed, "updated")).isEqualTo("2026-12-01T10:00:00Z");
    Element entry = (Element) feed.getElementsByTagName("entry").item(0);
    assertThat(entry.getElementsByTagName("title").item(0).getTextContent())
        .isEqualTo("[Wysoki] <b>A & B</b>\uD83D\uDD12");
    assertThat(entry.getElementsByTagName("summary").item(0).getTextContent())
        .endsWith("]]><script>x</script>");
    assertThat(entry.getElementsByTagName("published").getLength()).isZero();
    assertThat(feed.getElementsByTagName("script").getLength()).isZero();
  }

  @Test
  void emptyFeedIsStillValid() throws Exception {
    Document feed = parse(List.of());
    assertThat(text(feed, "id")).isEqualTo("https://inc.example/feeds/incidents.atom?org=a&q=x");
    assertThat(text(feed, "updated")).isEqualTo("1970-01-01T00:00:00Z");
  }

  private static Summary entry(String title, String summary) {
    return new Summary(
        "INC-A-B-2026-0001",
        "https://inc.example/incidents/INC-A-B-2026-0001",
        title,
        summary,
        Severity.HIGH,
        IncidentStatus.PUBLISHED,
        new Named("a", "A"),
        new Named("b", "B"),
        null,
        UPDATED,
        false,
        null,
        UPDATED);
  }

  private static Document parse(List<Summary> entries) throws Exception {
    return DocumentBuilderFactory.newDefaultInstance()
        .newDocumentBuilder()
        .parse(
            new ByteArrayInputStream(
                AtomFeed.write(
                    "https://inc.example/feeds/incidents.atom?org=a&q=x",
                    "https://inc.example/incidents",
                    entries)));
  }

  private static String text(Document document, String name) {
    return document.getElementsByTagName(name).item(0).getTextContent();
  }
}
