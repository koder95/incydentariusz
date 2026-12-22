package pl.koder95.incydentariusz.incident;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import pl.koder95.incydentariusz.common.RuleViolationException;

class IocValuesTest {

  @ParameterizedTest
  @CsvSource({
    "IP, 203.0.113.7, 203.0.113.7",
    "IP, 203[.]0[.]113[.]7, 203.0.113.7",
    "IP, 2001:0DB8:0:0:0:0:0:0001, 2001:db8::1",
    "IP, 2001:db8:0:1:1:1:1:1, 2001:db8:0:1:1:1:1:1",
    "IP, 2001:0:0:1:0:0:0:1, 2001:0:0:1::1",
    "IP, ::, ::",
    "IP, fe80::, fe80::",
    "IP, ::ffff:203.0.113.7, 203.0.113.7",
    "DOMAIN, Zly[.]Example., zly.example",
    "DOMAIN, żółw.example, xn--w-uga1v8h.example",
    "URL, hxxps://Zly[.]Example/Plik?A=B, https://zly.example/Plik?A=B",
    "URL, ldap://203.0.113.45:1389/Exploit, ldap://203.0.113.45:1389/Exploit",
    "URL, HTTP://Jan@ZLY.example, http://Jan@zly.example",
    "FILE_HASH, D41D8CD98F00B204E9800998ECF8427E, d41d8cd98f00b204e9800998ecf8427e",
    "IDENTITY, Jan@Zly.Example, jan@zly.example",
    "IDENTITY, DOMENA\\Jan, DOMENA\\Jan",
    "FILE, C:\\Temp\\Zly.exe, C:\\Temp\\Zly.exe",
    "OTHER, ' Mutex X ', Mutex X"
  })
  void normalizes(IocType type, String raw, String expected) {
    assertThat(IocValues.normalize(type, raw)).isEqualTo(expected);
    assertThat(IocValues.normalize(type, expected)).as("powtórna normalizacja").isEqualTo(expected);
  }

  @ParameterizedTest
  @CsvSource({
    "IP, 256.1.1.1",
    "IP, 1.2.3",
    "IP, 01.2.3.4",
    "IP, 203.0.113.0/24",
    "IP, zly.example",
    "IP, 1:2:3",
    "IP, fe80::1%eth0",
    "DOMAIN, localhost",
    "DOMAIN, 203.0.113.7",
    "DOMAIN, https://zly.example",
    "DOMAIN, zly example.com",
    "URL, zly.example/plik",
    "URL, javascript:alert(1)",
    "URL, https://",
    "FILE_HASH, xyz",
    "FILE_HASH, d41d8cd98f00b204",
    "OTHER, ' '"
  })
  void rejects(IocType type, String raw) {
    assertThatThrownBy(() -> IocValues.normalize(type, raw))
        .isInstanceOf(RuleViolationException.class);
  }

  @Test
  void rejectsMultilineAndTooLongValues() {
    assertThatThrownBy(() -> IocValues.normalize(IocType.FILE, "a\nb"))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> IocValues.normalize(IocType.OTHER, "x".repeat(1001)))
        .isInstanceOf(RuleViolationException.class);
  }
}
