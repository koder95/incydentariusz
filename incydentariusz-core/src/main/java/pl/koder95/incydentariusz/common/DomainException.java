package pl.koder95.incydentariusz.common;

/** Błąd logiki domenowej z komunikatem, który można pokazać użytkownikowi. */
public class DomainException extends RuntimeException {

  public DomainException(String message) {
    super(message);
  }
}
