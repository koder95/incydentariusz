package pl.koder95.incydentariusz.incident;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import pl.koder95.incydentariusz.common.RuleViolationException;

class IncidentIdTest {

  @Test
  void formatsWithUpperCaseSlugsAndPaddedNumber() {
    assertThat(new IncidentId("acme", "web", 2026, 42).format())
        .isEqualTo("INC-ACME-WEB-2026-0042");
  }

  @Test
  void numbersAbove9999AreNotTruncated() {
    IncidentId id = new IncidentId("acme", "web", 2026, 12345);
    assertThat(id.format()).isEqualTo("INC-ACME-WEB-2026-12345");
    assertThat(IncidentId.parse(id.format())).isEqualTo(id);
  }

  @Test
  void parsesCaseInsensitivelyAndTrims() {
    assertThat(IncidentId.parse(" inc-or1-ops-2026-0003 "))
        .isEqualTo(new IncidentId("or1", "ops", 2026, 3));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "INC-ACME-WEB-2026-042",
        "INC-AC-ME-WEB-2026-0042",
        "INC-A-WEB-2026-0042",
        "INC-ACME-WEB-26-0042",
        "INC-ACME-WEB-2026-0000",
        "CVE-2021-44228",
        "ACME-WEB-2026-0042"
      })
  void rejectsMalformedIds(String text) {
    assertThat(IncidentId.tryParse(text)).isEmpty();
    assertThatThrownBy(() -> IncidentId.parse(text)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void constructorValidatesSlugs() {
    assertThatThrownBy(() -> new IncidentId("ac-me", "web", 2026, 1))
        .isInstanceOf(RuleViolationException.class);
  }

  @Test
  void belongsToComparesSlugsIgnoringCase() {
    IncidentId id = IncidentId.parse("INC-ACME-WEB-2026-0042");
    assertThat(id.belongsTo("ACME", "web")).isTrue();
    assertThat(id.belongsTo("acme", "ops")).isFalse();
  }
}
