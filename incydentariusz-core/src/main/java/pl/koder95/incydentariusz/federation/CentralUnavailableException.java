package pl.koder95.incydentariusz.federation;

/** Centrala nie odpowiedziała albo odmówiła obsługi; trzeba spróbować później. */
public class CentralUnavailableException extends RuntimeException {
  CentralUnavailableException(String message) {
    super(message);
  }
}
