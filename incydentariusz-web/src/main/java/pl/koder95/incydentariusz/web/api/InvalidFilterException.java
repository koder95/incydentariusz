package pl.koder95.incydentariusz.web.api;

/** Niepoprawny filtr w adresie API albo kanału Atom; komunikat trafia do odpowiedzi 400. */
public class InvalidFilterException extends RuntimeException {

  InvalidFilterException(String message) {
    super(message);
  }
}
