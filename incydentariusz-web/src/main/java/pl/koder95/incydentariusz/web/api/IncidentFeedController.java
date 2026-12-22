package pl.koder95.incydentariusz.web.api;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.util.DigestUtils;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.web.view.ViewMapper;

/** Kanał Atom z ostatnio zmienionymi incydentami, w zakresie widocznym dla gościa (R-UI-6). */
@Controller
class IncidentFeedController {

  static final int ENTRIES = 50;

  private static final MediaType ATOM =
      new MediaType(MediaType.APPLICATION_ATOM_XML, StandardCharsets.UTF_8);

  private final IncidentService incidents;
  private final PublicIncidents publicIncidents;
  private final ViewMapper views;
  private final IncydentariuszProperties properties;

  IncidentFeedController(
      IncidentService incidents,
      PublicIncidents publicIncidents,
      ViewMapper views,
      IncydentariuszProperties properties) {
    this.incidents = incidents;
    this.publicIncidents = publicIncidents;
    this.views = views;
    this.properties = properties;
  }

  @GetMapping("/feeds/incidents.atom")
  ResponseEntity<byte[]> feed(@ModelAttribute("filters") PublicFilters filters) {
    Sort newest = Sort.by(Sort.Order.desc("updatedAt"), Sort.Order.desc("id"));
    List<PublicIncidents.Summary> entries =
        incidents
            .search(filters.query(views), PageRequest.of(0, ENTRIES, newest))
            .map(publicIncidents::summary)
            .getContent();
    byte[] body =
        AtomFeed.write(
            properties.baseUrl() + filters.url("/feeds/incidents.atom"),
            properties.baseUrl() + filters.url("/incidents"),
            entries);
    // Czytnik może przechować kanał, ale przed użyciem pyta o zmiany: ukryta później treść nie
    // zostaje w pamięciach podręcznych.
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noCache())
        .eTag('"' + DigestUtils.md5DigestAsHex(body) + '"')
        .contentType(ATOM)
        .body(body);
  }

  @ExceptionHandler
  ResponseEntity<String> invalid(InvalidFilterException e) {
    return ResponseEntity.badRequest()
        .contentType(new MediaType(MediaType.TEXT_PLAIN, StandardCharsets.UTF_8))
        .body(e.getMessage());
  }
}
