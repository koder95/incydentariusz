package pl.koder95.incydentariusz.web;

import com.samskivert.mustache.Mustache;
import com.samskivert.mustache.MustacheException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.LegalProperties;
import pl.koder95.incydentariusz.common.MarkdownRenderer;
import pl.koder95.incydentariusz.common.Retention;
import pl.koder95.incydentariusz.federation.SyncProperties;

/**
 * Teksty prawne instancji (R-LAW-2): wbudowane wzory wypełnione danymi operatora albo jego własne
 * pliki z katalogu {@code incydentariusz.legal.dir}. Powstają przy starcie, więc błąd we własnym
 * pliku zatrzymuje uruchomienie, zamiast wyjść na jaw u czytelnika.
 */
@Component
class LegalTexts {

  /** Strona prawna. */
  enum Page {
    PRIVACY("privacy", "Polityka prywatności"),
    TERMS("terms", "Regulamin"),
    CONTACT("contact", "Kontakt"),
    ACCESSIBILITY("accessibility", "Dostępność");

    private final String key;
    private final String title;

    Page(String key, String title) {
      this.key = key;
      this.title = title;
    }

    String title() {
      return title;
    }
  }

  private final Map<Page, String> html = new EnumMap<>(Page.class);

  LegalTexts(
      LegalProperties legal,
      IncydentariuszProperties properties,
      SyncProperties sync,
      MarkdownRenderer markdown) {
    Mustache.Compiler compiler =
        Mustache.compiler().escapeHTML(false).emptyStringIsFalse(true).nullValue("");
    Map<String, Object> values = values(legal, properties, sync);
    for (Page page : Page.values()) {
      try {
        String text = compiler.compile(source(page, legal.dir())).execute(values);
        html.put(page, markdown.render(text));
      } catch (MustacheException e) {
        throw new IllegalStateException(
            "Błąd w tekście prawnym „" + page.key + ".md”: " + e.getMessage(), e);
      }
    }
  }

  /** Bezpieczny HTML strony. */
  String html(Page page) {
    return html.get(page);
  }

  private static Map<String, Object> values(
      LegalProperties legal, IncydentariuszProperties properties, SyncProperties sync) {
    Map<String, Object> values = new HashMap<>();
    values.put("complete", legal.isComplete());
    values.put("operator", legal.operator().isEmpty() ? "(nie podano)" : legal.operator());
    values.put("email", legal.email().isEmpty() ? "(nie podano)" : legal.email());
    values.put("address", legal.address());
    values.put("nip", legal.nip());
    values.put("registry", legal.registry());
    values.put("dpo", legal.dataProtectionOfficer());
    values.put("hosting", legal.hosting());
    values.put("mailProvider", legal.mailProvider());
    values.put("transfers", legal.transfers());
    values.put("backupDays", legal.backupDays());
    values.put("baseUrl", properties.baseUrl());
    values.put("sends", !properties.isCentral() && sync.isConfigured());
    values.put("centralUrl", sync.centralUrl());
    values.put("minimumAge", LegalProperties.MINIMUM_AGE);
    values.put("unconfirmedDays", Retention.UNCONFIRMED_ACCOUNT_DAYS);
    values.put("linkDays", Retention.EXPIRED_LINK_DAYS);
    values.put("emailDays", Retention.EMAIL_DAYS);
    values.put("notificationMonths", Retention.NOTIFICATION_MONTHS);
    values.put("reportYears", Retention.CONTENT_REPORT_YEARS);
    return values;
  }

  private static String source(Page page, Path dir) {
    String name = page.key + ".md";
    try {
      if (dir != null) {
        if (!Files.isDirectory(dir)) {
          throw new IllegalStateException("Nie ma katalogu z tekstami prawnymi: " + dir);
        }
        Path own = dir.resolve(name);
        if (Files.exists(own)) {
          return Files.readString(own);
        }
      }
      return new ClassPathResource("legal/" + name).getContentAsString(StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException("Nie można odczytać tekstu prawnego " + name, e);
    }
  }
}
