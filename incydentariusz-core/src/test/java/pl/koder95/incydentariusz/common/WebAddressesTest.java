package pl.koder95.incydentariusz.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class WebAddressesTest {

  @Test
  void acceptsHttpAddressesAndEmptyInput() {
    assertThat(WebAddresses.optional(" https://acme.example/a?b=1 "))
        .isEqualTo("https://acme.example/a?b=1");
    assertThat(WebAddresses.optional("http://acme.example")).isEqualTo("http://acme.example");
    assertThat(WebAddresses.optional("  ")).isNull();
    assertThat(WebAddresses.optional(null)).isNull();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "javascript:alert(1)",
        "JavaScript://acme.example/%0aalert(1)",
        "data:text/html,x",
        "//acme.example",
        "acme.example",
        "https://",
        "https://zły adres"
      })
  void rejectsOtherSchemesAndIncompleteAddresses(String address) {
    assertThatThrownBy(() -> WebAddresses.optional(address))
        .isInstanceOf(RuleViolationException.class);
  }

  @Test
  void rejectsTooLongAddress() {
    assertThatThrownBy(() -> WebAddresses.optional("https://a.example/" + "x".repeat(500)))
        .isInstanceOf(RuleViolationException.class)
        .hasMessageContaining("500");
  }
}
