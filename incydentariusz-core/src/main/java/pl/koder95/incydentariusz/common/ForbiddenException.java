package pl.koder95.incydentariusz.common;

/** Użytkownik nie ma uprawnień do operacji. */
public class ForbiddenException extends DomainException {

  public ForbiddenException(String message) {
    super(message);
  }
}
