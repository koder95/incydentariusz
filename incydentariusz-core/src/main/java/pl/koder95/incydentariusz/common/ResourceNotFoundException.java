package pl.koder95.incydentariusz.common;

/** Szukany obiekt (organizacja, grupa, incydent…) nie istnieje. */
public class ResourceNotFoundException extends DomainException {

  public ResourceNotFoundException(String message) {
    super(message);
  }
}
