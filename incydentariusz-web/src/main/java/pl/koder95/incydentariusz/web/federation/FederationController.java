package pl.koder95.incydentariusz.web.federation;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import pl.koder95.incydentariusz.common.DomainException;
import pl.koder95.incydentariusz.common.ForbiddenException;
import pl.koder95.incydentariusz.federation.ForeignIncident;
import pl.koder95.incydentariusz.federation.ForeignIncidents;
import pl.koder95.incydentariusz.federation.IncidentMessage;
import pl.koder95.incydentariusz.federation.IncidentReception;
import pl.koder95.incydentariusz.federation.Informant;
import pl.koder95.incydentariusz.federation.SignedExchange;
import pl.koder95.incydentariusz.federation.StaleRevisionException;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.web.api.InvalidFilterException;
import pl.koder95.incydentariusz.web.api.PublicFilters;
import pl.koder95.incydentariusz.web.view.Pagers;
import pl.koder95.incydentariusz.web.view.ViewMapper;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** API centrali dla informatorów (R-FED-4). Informatora rozpoznaje {@link InformantTokenFilter}. */
@Controller
@RequestMapping(SignedExchange.BASE_PATH)
class FederationController {

  private static final Logger log = LoggerFactory.getLogger(FederationController.class);

  private final IncidentReception reception;
  private final SignedResponses responses;
  private final ForeignIncidents foreign;
  private final ViewMapper views;
  private final JsonMapper json = JsonMapper.builder().build();

  FederationController(
      IncidentReception reception,
      SignedResponses responses,
      ForeignIncidents foreign,
      ViewMapper views) {
    this.foreign = foreign;
    this.views = views;
    this.reception = reception;
    this.responses = responses;
  }

  /** Potwierdza podpisem, że to oficjalna centrala. */
  @GetMapping("/hello")
  void hello(HttpServletRequest request, HttpServletResponse response) throws IOException {
    responses.write(request, response, 200, Map.of("service", "incydentariusz", "version", 1));
  }

  /** Zgłoszenie się informatora: jego organizacje i decyzje o powiązaniach. */
  @PostMapping("/sync")
  void sync(HttpServletRequest request, HttpServletResponse response) throws IOException {
    responses.write(request, response, 200, reception.sync(informant(request)));
  }

  /**
   * Przyjmuje rewizję incydentu. 200 z {@code changed: false} oznacza rewizję już znaną, 409
   * starszą, 403 cudzą organizację, 422 niepoprawną treść.
   */
  @PutMapping("/incidents/{id}")
  void incident(@PathVariable String id, HttpServletRequest request, HttpServletResponse response)
      throws IOException {
    byte[] body;
    try (InputStream in = request.getInputStream()) {
      body = in.readNBytes(SignedExchange.MAX_BODY + 1);
    }
    if (body.length > SignedExchange.MAX_BODY) {
      responses.problem(request, response, 413, "Incydent jest za duży.");
      return;
    }
    IncidentMessage message;
    try {
      message = json.readValue(body, IncidentMessage.class);
    } catch (JacksonException e) {
      responses.problem(request, response, 400, "Niepoprawny JSON.");
      return;
    }
    IncidentId incident = IncidentId.tryParse(id).orElse(null);
    if (message == null || incident == null) {
      responses.problem(request, response, 400, "Niepoprawny identyfikator albo brak treści.");
      return;
    }
    boolean changed;
    try {
      changed = reception.receive(informant(request), incident, message);
    } catch (StaleRevisionException e) {
      responses.problem(request, response, 409, e.getMessage());
      return;
    } catch (ForbiddenException e) {
      responses.problem(request, response, 403, e.getMessage());
      return;
    } catch (DomainException | IllegalArgumentException e) {
      responses.problem(request, response, 422, e.getMessage());
      return;
    } catch (RuntimeException e) {
      log.error("Nie przyjęto incydentu {}.", incident.format(), e);
      responses.problem(request, response, 500, "Błąd centrali.");
      return;
    }
    responses.write(
        request, response, 200, Map.of("revision", message.revision(), "changed", changed));
  }

  /** Cudze incydenty z filtrami jak w publicznym API, bez organizacji pytającego (R-FED-6). */
  @GetMapping("/incidents")
  void foreign(
      PublicFilters filters,
      @RequestParam(defaultValue = "0") int page,
      HttpServletRequest request,
      HttpServletResponse response)
      throws IOException {
    ForeignIncident.Page found;
    try {
      found = foreign.search(informant(request), filters.builder(views), Pagers.number(page));
    } catch (InvalidFilterException e) {
      responses.problem(request, response, 400, e.getMessage());
      return;
    } catch (RuntimeException e) {
      log.error("Nie wyszukano incydentów dla informatora.", e);
      responses.problem(request, response, 500, "Błąd centrali.");
      return;
    }
    responses.write(request, response, 200, found);
  }

  /** Szczegóły cudzego incydentu. Szkic, własny i nieistniejący dają tę samą odpowiedź 404. */
  @GetMapping("/incidents/{id}")
  void foreign(@PathVariable String id, HttpServletRequest request, HttpServletResponse response)
      throws IOException {
    Optional<ForeignIncident> found =
        IncidentId.tryParse(id).flatMap(i -> foreign.find(informant(request), i));
    if (found.isEmpty()) {
      responses.problem(request, response, 404, "Nie ma takiego incydentu.");
      return;
    }
    responses.write(request, response, 200, found.get());
  }

  private static Informant informant(HttpServletRequest request) {
    return (Informant) request.getAttribute(InformantTokenFilter.INFORMANT);
  }
}
