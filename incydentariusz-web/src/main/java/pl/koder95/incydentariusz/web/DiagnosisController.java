package pl.koder95.incydentariusz.web;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pl.koder95.incydentariusz.access.AccessPolicy;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.incident.DiagnosisService;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.incident.IocType;
import pl.koder95.incydentariusz.incident.TimelineEntryType;
import pl.koder95.incydentariusz.web.security.CurrentAccount;
import pl.koder95.incydentariusz.web.view.DiagnosisForms;
import pl.koder95.incydentariusz.web.view.DiagnosisForms.Rejected;
import pl.koder95.incydentariusz.web.view.ViewMapper;

/** Edycja osi czasu, IoC i źródeł na stronie incydentu; uprawnienia jak do edycji jego treści. */
@Controller
@RequestMapping("/incidents/{publicId}")
class DiagnosisController {

  private final IncidentService incidents;
  private final DiagnosisService diagnosis;
  private final AccessPolicy access;
  private final CurrentAccount account;
  private final ViewMapper views;

  DiagnosisController(
      IncidentService incidents,
      DiagnosisService diagnosis,
      AccessPolicy access,
      CurrentAccount account,
      ViewMapper views) {
    this.incidents = incidents;
    this.diagnosis = diagnosis;
    this.access = access;
    this.account = account;
    this.views = views;
  }

  @PostMapping({"/timeline", "/timeline/{item}"})
  String saveEntry(
      @PathVariable String publicId,
      @PathVariable(required = false) Long item,
      @RequestParam(defaultValue = "") String type,
      @RequestParam(defaultValue = "") String on,
      @RequestParam(defaultValue = "") String time,
      @RequestParam(defaultValue = "") String text,
      RedirectAttributes redirect) {
    IncidentId id = editable(publicId);
    return save(
        id,
        DiagnosisForms.TIMELINE,
        item,
        Map.of("type", type, "on", on, "time", time, "text", text),
        redirect,
        () -> {
          TimelineEntryType phase = parse(TimelineEntryType.class, type);
          Instant occurredAt = moment(on, time);
          if (item == null) {
            diagnosis.addEntry(id, phase, occurredAt, time.isBlank(), text, account.get());
          } else {
            diagnosis.changeEntry(id, item, phase, occurredAt, time.isBlank(), text);
          }
        });
  }

  @PostMapping("/timeline/{item}/delete")
  String removeEntry(
      @PathVariable String publicId, @PathVariable long item, RedirectAttributes redirect) {
    IncidentId id = editable(publicId);
    diagnosis.removeEntry(id, item);
    return removed(id, DiagnosisForms.TIMELINE, redirect);
  }

  @PostMapping({"/iocs", "/iocs/{item}"})
  String saveIoc(
      @PathVariable String publicId,
      @PathVariable(required = false) Long item,
      @RequestParam(defaultValue = "") String type,
      @RequestParam(defaultValue = "") String value,
      @RequestParam(defaultValue = "") String note,
      RedirectAttributes redirect) {
    IncidentId id = editable(publicId);
    return save(
        id,
        DiagnosisForms.IOCS,
        item,
        Map.of("type", type, "value", value, "note", note),
        redirect,
        () -> {
          IocType kind = parse(IocType.class, type);
          if (item == null) {
            diagnosis.addIoc(id, kind, value, note);
          } else {
            diagnosis.changeIoc(id, item, kind, value, note);
          }
        });
  }

  @PostMapping("/iocs/{item}/delete")
  String removeIoc(
      @PathVariable String publicId, @PathVariable long item, RedirectAttributes redirect) {
    IncidentId id = editable(publicId);
    diagnosis.removeIoc(id, item);
    return removed(id, DiagnosisForms.IOCS, redirect);
  }

  @PostMapping({"/references", "/references/{item}"})
  String saveReference(
      @PathVariable String publicId,
      @PathVariable(required = false) Long item,
      @RequestParam(defaultValue = "") String label,
      @RequestParam(defaultValue = "") String url,
      RedirectAttributes redirect) {
    IncidentId id = editable(publicId);
    return save(
        id,
        DiagnosisForms.REFERENCES,
        item,
        Map.of("label", label, "url", url),
        redirect,
        () -> {
          if (item == null) {
            diagnosis.addReference(id, label, url);
          } else {
            diagnosis.changeReference(id, item, label, url);
          }
        });
  }

  @PostMapping("/references/{item}/delete")
  String removeReference(
      @PathVariable String publicId, @PathVariable long item, RedirectAttributes redirect) {
    IncidentId id = editable(publicId);
    diagnosis.removeReference(id, item);
    return removed(id, DiagnosisForms.REFERENCES, redirect);
  }

  /** Odrzucony formularz wraca z komunikatem i wpisaną treścią. */
  private static String save(
      IncidentId id,
      String section,
      Long item,
      Map<String, String> values,
      RedirectAttributes redirect,
      Runnable operation) {
    try {
      operation.run();
      redirect.addFlashAttribute("flash", item == null ? "Dodano wpis." : "Zapisano zmiany.");
    } catch (RuleViolationException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
      redirect.addFlashAttribute(
          "rejected", new Rejected(DiagnosisForms.key(section, item), values, e.getMessage()));
    }
    return back(id, section);
  }

  private static String removed(IncidentId id, String section, RedirectAttributes redirect) {
    redirect.addFlashAttribute("flash", "Usunięto wpis.");
    return back(id, section);
  }

  private static String back(IncidentId id, String section) {
    return "redirect:/incidents/" + id.format() + "#" + section;
  }

  /** Incydent, który bieżące konto może edytować (inaczej 404 dla cudzego szkicu albo 403). */
  private IncidentId editable(String publicId) {
    IncidentId id =
        IncidentId.tryParse(publicId).orElseThrow(() -> new NotFoundException(publicId));
    Incident incident = incidents.get(id);
    if (!access.canView(account.get(), incident)) {
      throw new NotFoundException(id.format());
    }
    AccessPolicy.require(access.canEdit(account.get(), incident));
    return id;
  }

  private Instant moment(String on, String time) {
    try {
      return on.isBlank()
          ? null
          : views.instant(
              LocalDate.parse(on.strip()), time.isBlank() ? null : LocalTime.parse(time.strip()));
    } catch (DateTimeParseException e) {
      throw new RuleViolationException("Podaj poprawną datę wpisu, a godzinę popraw albo pomiń.");
    }
  }

  private static <E extends Enum<E>> E parse(Class<E> type, String value) {
    try {
      return Enum.valueOf(type, value.strip().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      return null;
    }
  }
}
