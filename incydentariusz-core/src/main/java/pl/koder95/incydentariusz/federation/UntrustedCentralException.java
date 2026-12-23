package pl.koder95.incydentariusz.federation;

/** Dane albo klucz nie pochodzą od oficjalnej centrali (R-FED-5); trzeba je odrzucić. */
public class UntrustedCentralException extends RuntimeException {

  public UntrustedCentralException(String message) {
    super(message);
  }
}
