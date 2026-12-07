package pl.koder95.incydentariusz.web;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Brak zasobu o podanym identyfikatorze; kończy się stroną 404. */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class NotFoundException extends RuntimeException {

  public NotFoundException(String what) {
    super("Nie znaleziono: " + what);
  }
}
