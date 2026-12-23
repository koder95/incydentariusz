package pl.koder95.incydentariusz.web.api;

import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.web.view.Pagers;
import pl.koder95.incydentariusz.web.view.ViewMapper;

/**
 * Publiczne API incydentów, tylko do odczytu (R-UI-6). Odpowiada zawsze tak, jak widzi gość, także
 * zalogowanym, więc treść nie zależy od sesji.
 */
@RestController
@RequestMapping(path = "/api/v1/incidents", produces = MediaType.APPLICATION_JSON_VALUE)
class IncidentApiController {

  static final int MAX_SIZE = 100;

  private final IncidentService incidents;
  private final PublicIncidents publicIncidents;
  private final ViewMapper views;

  IncidentApiController(
      IncidentService incidents, PublicIncidents publicIncidents, ViewMapper views) {
    this.incidents = incidents;
    this.publicIncidents = publicIncidents;
    this.views = views;
  }

  /**
   * Strona listy.
   *
   * @param page numer strony od zera
   */
  record IncidentPage(
      List<PublicIncidents.Summary> items, int page, int size, long totalItems, int totalPages) {}

  @GetMapping
  IncidentPage list(
      @ModelAttribute("filters") PublicFilters filters,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size) {
    Page<Incident> found =
        incidents.search(
            filters.query(views),
            PageRequest.of(Pagers.number(page), Math.clamp(size, 1, MAX_SIZE)));
    return new IncidentPage(
        found.map(publicIncidents::summary).getContent(),
        found.getNumber(),
        found.getSize(),
        found.getTotalElements(),
        found.getTotalPages());
  }

  @GetMapping("/{id}")
  PublicIncidents.Detail detail(@PathVariable String id) {
    return publicIncidents
        .find(id)
        .orElseThrow(() -> new ResourceNotFoundException("Nie ma takiego incydentu."));
  }

  @ExceptionHandler
  ResponseEntity<ProblemDetail> notFound(ResourceNotFoundException e) {
    return problem(HttpStatus.NOT_FOUND, e.getMessage());
  }

  @ExceptionHandler
  ResponseEntity<ProblemDetail> invalid(InvalidFilterException e) {
    return problem(HttpStatus.BAD_REQUEST, e.getMessage());
  }

  @ExceptionHandler
  ResponseEntity<ProblemDetail> invalid(MethodArgumentTypeMismatchException e) {
    return problem(HttpStatus.BAD_REQUEST, "Parametr " + e.getName() + " musi być liczbą.");
  }

  private static ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail) {
    return ResponseEntity.status(status)
        .contentType(MediaType.APPLICATION_PROBLEM_JSON)
        .body(ProblemDetail.forStatusAndDetail(status, detail));
  }
}
