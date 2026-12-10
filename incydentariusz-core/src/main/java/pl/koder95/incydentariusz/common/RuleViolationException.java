package pl.koder95.incydentariusz.common;

/** Operacja narusza regułę domeny, np. zastrzeżony slug lub niedozwolone przejście statusu. */
public class RuleViolationException extends DomainException {

  public RuleViolationException(String message) {
    super(message);
  }
}
