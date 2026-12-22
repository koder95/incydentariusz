package pl.koder95.incydentariusz.incident;

import java.net.IDN;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import pl.koder95.incydentariusz.common.RuleViolationException;

/**
 * Sprawdzanie i normalizacja wskaźników kompromitacji. Ten sam wskaźnik ma zawsze tę samą postać,
 * więc da się znaleźć incydenty, które go współdzielą. Rozpoznaje zapis „rozbrojony”, używany w
 * raportach, żeby adresu nie dało się kliknąć (np. {@code hxxps://zly[.]example}).
 */
public final class IocValues {

  /** Największa długość wartości. */
  public static final int MAX_LENGTH = 1000;

  private static final Pattern IPV4 =
      Pattern.compile("(?:(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)(?:\\.(?!$)|$)){4}");
  private static final Pattern IPV6_CHARS = Pattern.compile("[0-9a-fA-F:.]*:[0-9a-fA-F:.]*");
  private static final Pattern DOMAIN =
      Pattern.compile(
          "(?=.{1,253}$)(?:[a-z0-9_](?:[a-z0-9_-]{0,61}[a-z0-9_])?\\.)+"
              + "(?!\\d+$)[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?");
  private static final Pattern URL =
      Pattern.compile("([a-zA-Z][a-zA-Z0-9+.-]*)://((?:[^/?#\\s@]*@)?)([^/?#\\s@]+)(\\S*)");
  private static final Pattern HEX = Pattern.compile("[0-9a-f]+");
  private static final Set<Integer> HASH_LENGTHS = Set.of(32, 40, 56, 64, 96, 128);

  private IocValues() {}

  /**
   * Sprawdza wartość i zwraca jej postać kanoniczną.
   *
   * @param type rodzaj wskaźnika
   * @param raw wartość wpisana przez użytkownika
   * @return wartość znormalizowana
   * @throws RuleViolationException gdy wartość jest pusta, za długa albo nie pasuje do rodzaju
   */
  public static String normalize(IocType type, String raw) {
    if (raw == null || raw.isBlank()) {
      throw new RuleViolationException("Podaj wartość wskaźnika.");
    }
    String value = raw.strip();
    if (value.length() > MAX_LENGTH) {
      throw new RuleViolationException("Wskaźnik może mieć najwyżej " + MAX_LENGTH + " znaków.");
    }
    if (value.chars().anyMatch(Character::isISOControl)) {
      throw new RuleViolationException("Wskaźnik musi mieścić się w jednym wierszu.");
    }
    String normalized =
        switch (type) {
          case IP -> ip(refang(value));
          case DOMAIN -> domain(refang(value));
          case URL -> url(refang(value));
          case FILE_HASH -> hash(value);
          case IDENTITY -> value.contains("@") ? value.toLowerCase(Locale.ROOT) : value;
          case FILE, OTHER -> value;
        };
    if (normalized.length() > MAX_LENGTH) {
      throw new RuleViolationException("Wskaźnik może mieć najwyżej " + MAX_LENGTH + " znaków.");
    }
    return normalized;
  }

  /**
   * Możliwe postacie szukanego wskaźnika. Szukający nie podaje rodzaju, więc wartość jest
   * normalizowana na każdy pasujący sposób.
   *
   * @param raw wpisany tekst, także w zapisie rozbrojonym
   * @return postacie kanoniczne; puste, gdy taki wskaźnik nie może istnieć
   */
  public static Set<String> candidates(String raw) {
    Set<String> values = new LinkedHashSet<>();
    for (IocType type : IocType.values()) {
      try {
        values.add(normalize(type, raw));
      } catch (RuleViolationException e) {
        // Wartość nie pasuje do tego rodzaju.
      }
    }
    return values;
  }

  private static String refang(String value) {
    return value
        .replaceFirst("(?i)^hxxp", "http")
        .replace("[.]", ".")
        .replace("(.)", ".")
        .replace("[:]", ":")
        .replace("[://]", "://");
  }

  private static String ip(String value) {
    String canonical = canonicalIp(value);
    if (canonical == null) {
      throw new RuleViolationException(
          "Podaj jeden adres IPv4 albo IPv6, np. 203.0.113.7 lub 2001:db8::7.");
    }
    return canonical;
  }

  private static String canonicalIp(String value) {
    if (IPV4.matcher(value).matches()) {
      return value;
    }
    if (!IPV6_CHARS.matcher(value).matches()) {
      return null;
    }
    try {
      // Sam zapis liczbowy z dwukropkiem: Java nie pyta wtedy serwera DNS.
      byte[] bytes = InetAddress.getByName(value).getAddress();
      return bytes.length == 4 ? InetAddress.getByAddress(bytes).getHostAddress() : ipv6(bytes);
    } catch (UnknownHostException e) {
      return null;
    }
  }

  /** Zapis IPv6 według RFC 5952: małe litery, bez zer wiodących, najdłuższy ciąg zer jako „::”. */
  private static String ipv6(byte[] bytes) {
    int[] groups = new int[8];
    for (int i = 0; i < 8; i++) {
      groups[i] = (bytes[2 * i] & 0xff) << 8 | bytes[2 * i + 1] & 0xff;
    }
    int start = -1;
    int length = 1;
    for (int i = 0; i < 8; i++) {
      int end = i;
      while (end < 8 && groups[end] == 0) {
        end++;
      }
      if (end - i > length) {
        start = i;
        length = end - i;
      }
    }
    StringBuilder text = new StringBuilder();
    for (int i = 0; i < 8; i++) {
      if (i == start) {
        text.append("::");
        i += length - 1;
        continue;
      }
      if (!text.isEmpty() && text.charAt(text.length() - 1) != ':') {
        text.append(':');
      }
      text.append(Integer.toHexString(groups[i]));
    }
    return text.toString();
  }

  private static String domain(String value) {
    String canonical = canonicalDomain(value);
    if (canonical == null) {
      throw new RuleViolationException("Podaj samą nazwę domeny, np. zly.example.");
    }
    return canonical;
  }

  private static String canonicalDomain(String value) {
    try {
      String name = value.endsWith(".") ? value.substring(0, value.length() - 1) : value;
      String ascii = IDN.toASCII(name, IDN.ALLOW_UNASSIGNED).toLowerCase(Locale.ROOT);
      return DOMAIN.matcher(ascii).matches() ? ascii : null;
    } catch (IllegalArgumentException e) {
      return null;
    }
  }

  private static String url(String value) {
    Matcher m = URL.matcher(value);
    if (!m.matches()) {
      throw new RuleViolationException("Podaj pełny adres URL, np. https://zly.example/plik.");
    }
    // Wielkość liter nie ma znaczenia tylko w schemacie i nazwie hosta; ścieżka zostaje bez zmian.
    return m.group(1).toLowerCase(Locale.ROOT)
        + "://"
        + m.group(2)
        + m.group(3).toLowerCase(Locale.ROOT)
        + m.group(4);
  }

  private static String hash(String value) {
    String hex = value.toLowerCase(Locale.ROOT);
    if (!HEX.matcher(hex).matches() || !HASH_LENGTHS.contains(hex.length())) {
      throw new RuleViolationException(
          "Podaj szesnastkowy skrót pliku: MD5, SHA-1, SHA-224, SHA-256, SHA-384 albo SHA-512.");
    }
    return hex;
  }
}
