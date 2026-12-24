package pl.koder95.incydentariusz.federation;

import pl.koder95.incydentariusz.common.DomainException;

/** Centrala ma już nowszą rewizję incydentu. */
public class StaleRevisionException extends DomainException {
  StaleRevisionException(int received, int current) {
    super("Centrala ma nowszą rewizję (%d) niż wysłana (%d).".formatted(current, received));
  }
}
