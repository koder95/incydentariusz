package pl.koder95.incydentariusz.federation;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Klucz roboczy centrali. Potrzebny tylko w trybie {@code CENTRAL}.
 *
 * @param key prywatny klucz roboczy; sekret, tylko ze środowiska
 * @param authorization upoważnienie podpisane kluczem głównym
 */
@ConfigurationProperties("incydentariusz.central")
public record CentralKeyProperties(String key, String authorization) {

  /** Bez klucza, żeby nie trafił do dziennika. */
  @Override
  public String toString() {
    return "CentralKeyProperties[key=***, authorization=" + authorization + "]";
  }
}
