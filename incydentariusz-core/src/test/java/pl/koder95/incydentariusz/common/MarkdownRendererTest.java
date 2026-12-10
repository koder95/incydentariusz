package pl.koder95.incydentariusz.common;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MarkdownRendererTest {

  private final MarkdownRenderer markdown = new MarkdownRenderer();

  @Test
  void rendersCommonFormatting() {
    assertThat(markdown.render("### Przebieg\n\n- **pogrubienie** i `kod`"))
        .contains("<h3>Przebieg</h3>", "<li><strong>pogrubienie</strong> i <code>kod</code></li>");
  }

  @Test
  void rawHtmlIsShownAsText() {
    String html = markdown.render("<script>alert(1)</script> <img src=x onerror=alert(1)>");
    assertThat(html).doesNotContain("<script", "<img").contains("&lt;script&gt;");
  }

  @Test
  void dangerousLinksAreRemovedAndSafeOnesGetRel() {
    assertThat(markdown.render("[x](javascript:alert(1))")).doesNotContain("javascript:");
    assertThat(markdown.render("[NVD](https://nvd.nist.gov)"))
        .contains("href=\"https://nvd.nist.gov\"", "rel=\"nofollow noopener noreferrer\"");
  }

  @Test
  void imagesAreDropped() {
    assertThat(markdown.render("![logo](https://example.com/x.png)")).doesNotContain("<img");
  }

  @Test
  void emptyInputGivesEmptyOutput() {
    assertThat(markdown.render(null)).isEmpty();
    assertThat(markdown.render("  ")).isEmpty();
  }
}
