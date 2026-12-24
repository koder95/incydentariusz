package pl.koder95.incydentariusz.incident;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.common.WebAddresses;
import pl.koder95.incydentariusz.federation.IncidentMessage;
import pl.koder95.incydentariusz.user.AppUser;

/**
 * Oś czasu, wskaźniki kompromitacji i źródła incydentu. Uprawnienia sprawdza warstwa web (edycja
 * jak dla treści incydentu, odczyt jak dla szczegółów); serwis pilnuje reguł domeny.
 */
@Service
@Transactional
public class DiagnosisService {

  /** Największa długość wpisu osi czasu. */
  public static final int MAX_ENTRY_LENGTH = 10_000;

  /** Tolerancja zegara przeglądarki przy wpisie „teraz”. */
  private static final Duration CLOCK_SKEW = Duration.ofMinutes(5);

  private final IncidentService incidents;
  private final TimelineEntryRepository timeline;
  private final IncidentIocRepository iocs;
  private final IncidentReferenceRepository references;
  private final ApplicationEventPublisher events;
  private final Clock clock;
  private final IncydentariuszProperties properties;

  DiagnosisService(
      IncidentService incidents,
      TimelineEntryRepository timeline,
      IncidentIocRepository iocs,
      IncidentReferenceRepository references,
      ApplicationEventPublisher events,
      Clock clock,
      IncydentariuszProperties properties) {
    this.properties = properties;
    this.incidents = incidents;
    this.timeline = timeline;
    this.iocs = iocs;
    this.references = references;
    this.events = events;
    this.clock = clock;
  }

  /** Diagnoza incydentu; pokazuj ją tylko osobom, które widzą szczegóły. */
  @Transactional(readOnly = true)
  public Diagnosis of(Incident incident) {
    Long id = incident.getId();
    return new Diagnosis(
        // W obrębie dnia najpierw wpisy bez godziny, potem według godzin.
        timeline.findByIncidentIdOrderByIdAsc(id).stream()
            .sorted(
                Comparator.comparing((TimelineEntry e) -> day(e.getOccurredAt()))
                    .thenComparing(e -> !e.isDateOnly())
                    .thenComparing(e -> e.isDateOnly() ? Instant.EPOCH : e.getOccurredAt()))
            .toList(),
        iocs.findByIncidentIdOrderByTypeAscValueAsc(id),
        references.findByIncidentIdOrderByIdAsc(id));
  }

  /**
   * Dodaje wpis osi czasu i powiadamia subskrybentów (po zatwierdzeniu transakcji).
   *
   * @param id incydent
   * @param type faza
   * @param occurredAt kiedy to się stało; nie może być w przyszłości
   * @param dateOnly czy znany jest tylko dzień; {@code occurredAt} wskazuje wtedy jego południe
   * @param textMd treść w Markdownie
   * @param actor osoba dodająca wpis
   */
  public TimelineEntry addEntry(
      IncidentId id,
      TimelineEntryType type,
      Instant occurredAt,
      boolean dateOnly,
      String textMd,
      AppUser actor) {
    Incident incident = change(id);
    TimelineEntry entry = new TimelineEntry(incident, actor, clock.instant());
    describe(entry, type, occurredAt, dateOnly, textMd, latest(dateOnly));
    timeline.save(entry);
    events.publishEvent(
        new TimelineEntryAdded(incident.getId(), actor == null ? null : actor.getId()));
    return entry;
  }

  /** Dodaje wpis osi czasu ze znaną godziną. */
  public TimelineEntry addEntry(
      IncidentId id, TimelineEntryType type, Instant occurredAt, String textMd, AppUser actor) {
    return addEntry(id, type, occurredAt, false, textMd, actor);
  }

  /** Poprawia wpis osi czasu. Autor zostaje ten sam, a subskrybenci nie dostają powiadomienia. */
  public TimelineEntry changeEntry(
      IncidentId id,
      long entryId,
      TimelineEntryType type,
      Instant occurredAt,
      boolean dateOnly,
      String textMd) {
    TimelineEntry entry = found(timeline.findByIdAndIncidentId(entryId, change(id).getId()));
    describe(entry, type, occurredAt, dateOnly, textMd, latest(dateOnly));
    return entry;
  }

  public void removeEntry(IncidentId id, long entryId) {
    timeline.delete(found(timeline.findByIdAndIncidentId(entryId, change(id).getId())));
  }

  /**
   * Dodaje wskaźnik kompromitacji.
   *
   * @throws RuleViolationException gdy wartość nie pasuje do rodzaju albo incydent już ją ma
   */
  public IncidentIoc addIoc(IncidentId id, IocType type, String value, String note) {
    Incident incident = change(id);
    IncidentIoc ioc = new IncidentIoc(incident, clock.instant());
    describe(incident, ioc, type, value, note);
    return iocs.save(ioc);
  }

  public IncidentIoc changeIoc(IncidentId id, long iocId, IocType type, String value, String note) {
    Incident incident = change(id);
    IncidentIoc ioc = found(iocs.findByIdAndIncidentId(iocId, incident.getId()));
    describe(incident, ioc, type, value, note);
    return ioc;
  }

  public void removeIoc(IncidentId id, long iocId) {
    iocs.delete(found(iocs.findByIdAndIncidentId(iocId, change(id).getId())));
  }

  /**
   * Dodaje źródło.
   *
   * @throws RuleViolationException gdy brakuje etykiety albo adres nie jest pełnym adresem HTTPS
   */
  public IncidentReference addReference(IncidentId id, String label, String url) {
    IncidentReference reference = new IncidentReference(change(id), clock.instant());
    describe(reference, label, url);
    return references.save(reference);
  }

  public IncidentReference changeReference(
      IncidentId id, long referenceId, String label, String url) {
    IncidentReference reference =
        found(references.findByIdAndIncidentId(referenceId, change(id).getId()));
    describe(reference, label, url);
    return reference;
  }

  public void removeReference(IncidentId id, long referenceId) {
    references.delete(found(references.findByIdAndIncidentId(referenceId, change(id).getId())));
  }

  /**
   * Zastępuje całą diagnozę treścią przysłaną przez informatora, według tych samych reguł co ręczna
   * edycja. Niezmienione części zostają w bazie.
   *
   * @return czy przybył wpis osi czasu
   */
  @Transactional(propagation = Propagation.MANDATORY)
  boolean replace(
      Incident incident,
      List<IncidentMessage.Event> events,
      List<IncidentMessage.Ioc> indicators,
      List<IncidentMessage.Reference> sources) {
    Diagnosis current = of(incident);
    Instant now = clock.instant();
    List<IncidentMessage.Event> before =
        current.timeline().stream()
            .map(e ->
                new IncidentMessage.Event(
                    e.getType(), e.getOccurredAt(), e.isDateOnly(), e.getTextMd()))
            .toList();
    if (!before.equals(events)) {
      timeline.deleteAll(current.timeline());
      for (IncidentMessage.Event e : events) {
        TimelineEntry entry = new TimelineEntry(incident, null, now);
        boolean dateOnly = Boolean.TRUE.equals(e.dateOnly());
        // Informator w innej strefie czasowej może mieć już następny dzień.
        Instant latest = dateOnly ? now.plus(Duration.ofDays(1)) : latest(false);
        describe(entry, e.type(), e.occurredAt(), dateOnly, e.text(), latest);
        timeline.save(entry);
      }
    }
    if (!current.iocs().stream()
        .map(i -> new IncidentMessage.Ioc(i.getType(), i.getValue(), i.getNote()))
        .toList()
        .equals(indicators)) {
      iocs.deleteAll(current.iocs());
      iocs.flush();
      for (IncidentMessage.Ioc i : indicators) {
        IncidentIoc ioc = new IncidentIoc(incident, now);
        describe(incident, ioc, i.type(), i.value(), i.note());
        iocs.save(ioc);
      }
    }
    if (!current.references().stream()
        .map(r -> new IncidentMessage.Reference(r.getLabel(), r.getUrl()))
        .toList()
        .equals(sources)) {
      references.deleteAll(current.references());
      for (IncidentMessage.Reference r : sources) {
        IncidentReference reference = new IncidentReference(incident, now);
        describe(reference, r.label(), r.url());
        references.save(reference);
      }
    }
    return events.size() > before.size();
  }

  /** Incydent zablokowany na czas zmiany, z nową datą aktualizacji. */
  private Incident change(IncidentId id) {
    Incident incident = incidents.lock(id);
    // Data aktualizacji jest publiczna, więc przy ukrytych szczegółach zdradzałaby prace zespołu.
    if (!incident.isDetailsHidden()) {
      incident.touch(clock.instant());
    }
    return incident;
  }

  private LocalDate day(Instant instant) {
    return LocalDate.ofInstant(instant, properties.timeZone());
  }

  /** Najpóźniejsza chwila wpisu; bez godziny można podać także dzisiejszy dzień. */
  private Instant latest(boolean dateOnly) {
    Instant now = clock.instant();
    return dateOnly
        ? day(now).plusDays(1).atStartOfDay(properties.timeZone()).toInstant()
        : now.plus(CLOCK_SKEW);
  }

  private void describe(
      TimelineEntry entry,
      TimelineEntryType type,
      Instant occurredAt,
      boolean dateOnly,
      String textMd,
      Instant latest) {
    if (type == null) {
      throw new RuleViolationException("Wybierz fazę wpisu.");
    }
    if (occurredAt == null) {
      throw new RuleViolationException("Podaj datę wpisu.");
    }
    if (occurredAt.isAfter(latest)) {
      throw new RuleViolationException("Wpis osi czasu nie może dotyczyć przyszłości.");
    }
    entry.describe(
        type,
        occurredAt,
        dateOnly,
        required(textMd, MAX_ENTRY_LENGTH, "treść wpisu"),
        clock.instant());
  }

  private void describe(
      Incident incident, IncidentIoc ioc, IocType type, String value, String note) {
    if (type == null) {
      throw new RuleViolationException("Wybierz rodzaj wskaźnika.");
    }
    String normalized = IocValues.normalize(type, value);
    String text = note == null || note.isBlank() ? null : required(note, 500, "notatkę");
    if (type == IocType.OTHER && text == null) {
      throw new RuleViolationException("Wskaźnik innego rodzaju opisz w notatce.");
    }
    iocs.findByIncidentIdAndTypeAndValue(incident.getId(), type, normalized)
        .filter(other -> !other.getId().equals(ioc.getId()))
        .ifPresent(other -> {
          throw new RuleViolationException("Incydent ma już ten wskaźnik.");
        });
    ioc.describe(type, normalized, text);
  }

  private static void describe(IncidentReference reference, String label, String url) {
    String text = required(label, 200, "etykietę źródła");
    String address = WebAddresses.optional(url);
    if (address == null || !address.toLowerCase(Locale.ROOT).startsWith("https://")) {
      throw new RuleViolationException("Podaj pełny adres źródła zaczynający się od https://.");
    }
    reference.describe(text, address);
  }

  private static String required(String text, int max, String what) {
    if (text == null || text.isBlank()) {
      throw new RuleViolationException("Podaj " + what + ".");
    }
    String stripped = text.strip();
    if (stripped.length() > max) {
      throw new RuleViolationException("Tekst może mieć najwyżej " + max + " znaków.");
    }
    return stripped;
  }

  private static <T> T found(Optional<T> item) {
    return item.orElseThrow(() -> new ResourceNotFoundException("Nie ma takiego wpisu."));
  }
}
