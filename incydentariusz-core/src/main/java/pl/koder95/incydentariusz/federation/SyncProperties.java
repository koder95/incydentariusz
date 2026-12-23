package pl.koder95.incydentariusz.federation;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.common.WebAddresses;

/**
 * Połączenie informatora z centralą. Bez adresu albo tokenu synchronizacja jest wyłączona.
 *
 * @param centralUrl adres centrali; HTTPS, a HTTP tylko na tym samym komputerze
 * @param token token {@code inf_…}; sekret, tylko ze środowiska
 * @param shareHiddenDetails czy wysyłać także ukryte szczegóły (odradzane)
 * @param shareAttachments czy wysyłać informację, że incydent ma załączniki
 */
@ConfigurationProperties("incydentariusz.sync")
public record SyncProperties(
    String centralUrl, String token, boolean shareHiddenDetails, boolean shareAttachments) {

  public SyncProperties {
    token = token == null || token.isBlank() ? null : token.strip();
    centralUrl = centralUrl == null || centralUrl.isBlank() ? null : address(centralUrl.strip());
  }

  public boolean isConfigured() {
    return centralUrl != null && token != null;
  }

  /** Zmiana tych ustawień wymaga ponownego wysłania wszystkich incydentów. */
  String fingerprint() {
    return centralUrl + " hidden=" + shareHiddenDetails + " attachments=" + shareAttachments;
  }

  private static String address(String raw) {
    try {
      URI uri = URI.create(raw);
      boolean local =
          "localhost".equalsIgnoreCase(uri.getHost()) || "127.0.0.1".equals(uri.getHost());
      if (local && "http".equalsIgnoreCase(uri.getScheme())) {
        return raw.replaceAll("/+$", "");
      }
      return WebAddresses.instance(raw);
    } catch (RuleViolationException | IllegalArgumentException e) {
      throw new IllegalArgumentException(
          "INCYDENTARIUSZ_CENTRAL_URL musi być adresem https:// bez parametrów i danych"
              + " logowania.");
    }
  }

  /** Bez tokenu, żeby nie trafił do dziennika. */
  @Override
  public String toString() {
    return "SyncProperties[" + fingerprint() + ", token=***]";
  }
}
