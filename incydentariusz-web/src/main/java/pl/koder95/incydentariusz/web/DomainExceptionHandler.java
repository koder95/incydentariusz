package pl.koder95.incydentariusz.web;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import pl.koder95.incydentariusz.common.ForbiddenException;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;

/** Błędy modułu logiki jako zwykłe strony błędów: brak obiektu to 404, brak uprawnień to 403. */
@ControllerAdvice
class DomainExceptionHandler {

  @ExceptionHandler(ResourceNotFoundException.class)
  void notFound(HttpServletResponse response) throws IOException {
    response.sendError(HttpStatus.NOT_FOUND.value());
  }

  @ExceptionHandler(ForbiddenException.class)
  void forbidden(HttpServletResponse response) throws IOException {
    response.sendError(HttpStatus.FORBIDDEN.value());
  }
}
