package pl.koder95.incydentariusz.web;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;

/** Brak obiektu w module logiki to w przeglądarce zwykła strona 404. */
@ControllerAdvice
class DomainExceptionHandler {

  @ExceptionHandler(ResourceNotFoundException.class)
  void notFound(HttpServletResponse response) throws IOException {
    response.sendError(HttpStatus.NOT_FOUND.value());
  }
}
