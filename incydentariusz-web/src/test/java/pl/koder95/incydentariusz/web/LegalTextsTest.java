package pl.koder95.incydentariusz.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.InstanceMode;
import pl.koder95.incydentariusz.common.LegalProperties;
import pl.koder95.incydentariusz.common.MarkdownRenderer;
import pl.koder95.incydentariusz.federation.SyncProperties;
import pl.koder95.incydentariusz.web.LegalTexts.Page;

class LegalTextsTest {

  @TempDir Path dir;

  @Test
  void templatesNameOnlyWhatOperatorGave() {
    LegalTexts texts = texts(legal("Jan <b>Testowy</b>", "jan_t@example.test", null), null);
    assertThat(texts.html(Page.TERMS))
        .contains("Jan &lt;b&gt;Testowy&lt;/b&gt;", "https://serwis.example", "co najmniej 16 lat")
        .doesNotContain("NIP", "<b>Testowy", "niepełny", "{{");
    assertThat(texts.html(Page.CONTACT)).contains("jan_t").doesNotContain("Adres:", "NIP");
    assertThat(texts.html(Page.PRIVACY))
        .contains("Nie przekazujemy danych poza Europejski Obszar Gospodarczy")
        .doesNotContain("Centrali rejestru", "Inspektor");
  }

  @Test
  void connectedInformantAdmitsSendingToCentral() {
    assertThat(texts(legal("Firma", "a@example.test", null), "inf_token").html(Page.PRIVACY))
        .contains("Centrali rejestru (https://incydenty.koder95.pl)");
  }

  @Test
  void missingOperatorIsSaidOpenlyAndStopsRegistrationOnlyWhenRequired() {
    LegalProperties missing = legal("", "a@example.test", null);
    assertThat(texts(missing, null).html(Page.PRIVACY)).contains("niepełny");
    assertThat(missing.allowsRegistration()).isFalse();
    assertThat(legal("Firma", "a@example.test", null).allowsRegistration()).isTrue();
    assertThat(legal("Firma", " ", null).allowsRegistration()).isFalse();
  }

  @Test
  void ownTextReplacesTemplateAndIsSanitized() throws Exception {
    Files.writeString(dir.resolve("terms.md"), "## Nasz\n\n{{operator}} <script>x</script>");
    LegalTexts texts = texts(legal("Firma", "a@example.test", dir), null);
    assertThat(texts.html(Page.TERMS)).contains("<h2>Nasz</h2>", "Firma").doesNotContain("<script");
    assertThat(texts.html(Page.PRIVACY)).contains("Twoje prawa");
  }

  @Test
  void brokenOwnTextStopsStart() throws Exception {
    Files.writeString(dir.resolve("privacy.md"), "{{nieznane}}");
    LegalProperties broken = legal("Firma", "a@example.test", dir);
    assertThatThrownBy(() -> texts(broken, null))
        .hasMessageContaining("privacy.md")
        .hasMessageContaining("nieznane");
    LegalProperties nowhere = legal("Firma", "a@example.test", dir.resolve("brak"));
    assertThatThrownBy(() -> texts(nowhere, null)).hasMessageContaining("brak");
  }

  private static LegalProperties legal(String operator, String email, Path dir) {
    return new LegalProperties(
        operator, email, "", null, null, null, null, null, null, 30, dir, null, true);
  }

  private static LegalTexts texts(LegalProperties legal, String token) {
    return new LegalTexts(
        legal,
        new IncydentariuszProperties(
            null,
            null,
            List.of(),
            ZoneId.of("Europe/Warsaw"),
            false,
            "https://serwis.example",
            null,
            InstanceMode.INFORMANT),
        new SyncProperties(null, token, false, false),
        new MarkdownRenderer());
  }
}
