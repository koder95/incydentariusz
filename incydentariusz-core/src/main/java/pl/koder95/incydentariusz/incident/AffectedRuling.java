package pl.koder95.incydentariusz.incident;

import java.time.Instant;

/**
 * Stan powiązania w centrali, przekazywany informatorowi (R-FED-10).
 *
 * @param incident identyfikator incydentu
 * @param reference slug organizacji albo {@code organizacja/projekt}
 * @param hideRequestedAt chwila najnowszego wniosku o ukrycie, który centrala zna; nowszy czeka
 *     jeszcze na wysłanie
 */
public record AffectedRuling(
    String incident,
    String reference,
    State state,
    boolean hidden,
    HideRequest hideRequest,
    Instant hideRequestedAt) {

  /** Rozstrzygnięcie. */
  public enum State {
    PENDING,
    CONFIRMED,
    REJECTED,
    SEVERED
  }
}
