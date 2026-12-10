package pl.koder95.incydentariusz.common;

import org.commonmark.node.Node;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.owasp.html.HtmlPolicyBuilder;
import org.owasp.html.PolicyFactory;
import org.owasp.html.Sanitizers;
import org.springframework.stereotype.Component;

/**
 * Zamienia Markdown na bezpieczny HTML.
 *
 * <p>Surowy HTML w Markdownie jest wyświetlany jako tekst, a wynik dodatkowo przechodzi przez
 * sanitizer OWASP z białą listą znaczników: akapity, nagłówki, listy, cytaty, kod, tabele i linki
 * HTTP(S) lub mailto z {@code rel="nofollow noopener noreferrer"}. Obrazki są usuwane.
 */
@Component
public class MarkdownRenderer {

  private static final PolicyFactory POLICY =
      Sanitizers.FORMATTING
          .and(Sanitizers.BLOCKS)
          .and(Sanitizers.TABLES)
          .and(
              new HtmlPolicyBuilder()
                  .allowElements("a")
                  .allowAttributes("href")
                  .onElements("a")
                  .allowStandardUrlProtocols()
                  .requireRelsOnLinks("nofollow", "noopener", "noreferrer")
                  .allowElements("pre", "code", "hr", "br")
                  .toFactory());

  private final Parser parser = Parser.builder().build();
  private final HtmlRenderer renderer =
      HtmlRenderer.builder().escapeHtml(true).sanitizeUrls(true).build();

  /**
   * Renderuje Markdown.
   *
   * @param markdown tekst w Markdownie; może być {@code null}
   * @return bezpieczny HTML albo pusty tekst
   */
  public String render(String markdown) {
    if (markdown == null || markdown.isBlank()) {
      return "";
    }
    Node document = parser.parse(markdown);
    return POLICY.sanitize(renderer.render(document)).strip();
  }
}
