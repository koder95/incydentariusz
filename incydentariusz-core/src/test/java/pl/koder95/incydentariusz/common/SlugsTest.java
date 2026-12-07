package pl.koder95.incydentariusz.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SlugsTest {

  @Test
  void normalizesCaseAndWhitespace() {
    assertThat(Slugs.requireIdPart("  ACME ")).isEqualTo("acme");
    assertThat(Slugs.normalize("  ")).isNull();
  }

  @ParameterizedTest
  @ValueSource(strings = {"a", "or-1", "abcdefghijklmnopq", "ąę", "a_b", ""})
  void rejectsInvalidIdParts(String slug) {
    assertThatThrownBy(() -> Slugs.requireIdPart(slug)).isInstanceOf(RuleViolationException.class);
  }

  @Test
  void projectSlugsMayContainInnerHyphens() {
    assertThat(Slugs.requireHyphenated("Sklep-WWW")).isEqualTo("sklep-www");
    assertThatThrownBy(() -> Slugs.requireHyphenated("-sklep"))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> Slugs.requireHyphenated("sklep-"))
        .isInstanceOf(RuleViolationException.class);
  }
}
