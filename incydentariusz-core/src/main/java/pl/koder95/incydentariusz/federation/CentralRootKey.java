package pl.koder95.incydentariusz.federation;

import java.security.PublicKey;

/**
 * Publiczny klucz główny właściciela, wbudowany w aplikację (R-FED-5). Celowo nie ma ustawienia,
 * które go podmienia: kto mógłby zmienić ten klucz, mógłby podać informatorom fałszywą centralę.
 *
 * @param key klucz albo {@code null}, dopóki właściciel go nie wygenerował
 */
public record CentralRootKey(PublicKey key) {

  /**
   * Zawartość pliku {@code root-public.txt} z narzędzia {@code central-keys root}. Zmienia ją tylko
   * właściciel projektu.
   */
  private static final String EMBEDDED = "";

  /** Klucz wbudowany w tę wersję aplikacji. */
  public static CentralRootKey embedded() {
    return new CentralRootKey(EMBEDDED.isBlank() ? null : CentralKeys.publicKey(EMBEDDED));
  }
}
