package pl.koder95.incydentariusz.federation;

import java.time.Instant;
import java.util.List;
import pl.koder95.incydentariusz.incident.AffectedRuling;

/**
 * Odpowiedź centrali na cykliczne zgłoszenie się informatora.
 *
 * @param informant numer {@code INF-NNNN} tej instancji
 * @param organizations slugi organizacji, których incydenty centrala przyjmuje od informatora
 * @param rulings stan powiązań jego incydentów z obcymi organizacjami (R-FED-10)
 */
public record SyncReply(
    String informant, List<String> organizations, List<AffectedRuling> rulings, Instant at) {
  public SyncReply {
    organizations = organizations == null ? List.of() : List.copyOf(organizations);
    rulings = rulings == null ? List.of() : List.copyOf(rulings);
  }
}
