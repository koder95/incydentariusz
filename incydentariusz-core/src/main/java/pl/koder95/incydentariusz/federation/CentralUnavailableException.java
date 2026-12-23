package pl.koder95.incydentariusz.federation;

/** Centrala nie odpowiedziała albo odmówiła obsługi; przebieg trzeba powtórzyć później. */
class CentralUnavailableException extends RuntimeException {
  CentralUnavailableException(String message) {
    super(message);
  }
}
