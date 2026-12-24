package pl.koder95.incydentariusz.incident;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.user.AppUser;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/** Historia zmian incydentu (R-INC-9). Kto co widzi, rozstrzyga warstwa web przez AccessPolicy. */
@Service
@Transactional(readOnly = true)
public class RevisionService {

  /** Liczba najnowszych rewizji na stronie incydentu; starsze są dostępne z widoku rewizji. */
  static final Limit LATEST = Limit.of(10);

  /** Pola, o których zmianie nie wiedzą osoby spoza zespołu. */
  private static final Set<RevisionField> TEAM_ONLY =
      Set.of(RevisionField.VISIBILITY, RevisionField.AFFECTED);

  private final IncidentRevisionRepository revisions;
  private final Clock clock;
  private final ObjectMapper json = JsonMapper.builder().build();

  RevisionService(IncidentRevisionRepository revisions, Clock clock) {
    this.revisions = revisions;
    this.clock = clock;
  }

  /** Najnowsze rewizje, od ostatniej; dla zespołu organizacji. */
  public List<RevisionEntry> latest(Incident incident) {
    return revisions.entries(incident.getId(), LATEST);
  }

  /**
   * Najnowsze zmiany dla osób spoza zespołu: bez szkicu, bez zmian zapisanych przy ukrytych
   * szczegółach i bez informacji, że szczegóły ukryto albo odsłonięto (R-INC-8). Zmiana dodatkowych
   * podmiotów też jest pomijana, bo zdradzałaby wskazanie, którego organizacja nie potwierdziła.
   */
  public List<RevisionEntry> latestPublic(Incident incident) {
    return revisions.publicEntries(incident.getId(), LATEST).stream()
        .map(e ->
            new RevisionEntry(
                e.number(),
                e.kind(),
                e.changed().stream().filter(f -> !TEAM_ONLY.contains(f)).toList(),
                e.status(),
                e.detailsHidden(),
                null,
                e.at()))
        .toList();
  }

  /**
   * Rewizja z treścią i treścią poprzednią; dla zespołu organizacji.
   *
   * @throws ResourceNotFoundException gdy incydent nie ma takiej rewizji
   */
  public Revision get(Incident incident, int number) {
    RevisionEntry entry =
        revisions
            .entry(incident.getId(), number)
            .orElseThrow(() -> new ResourceNotFoundException("Nie ma rewizji " + number + "."));
    return new Revision(
        entry,
        content(incident, number).orElseThrow(),
        content(incident, number - 1).orElse(null),
        content(incident, number + 1).isEmpty());
  }

  /** Zapisuje pierwszą rewizję nowego incydentu. */
  @Transactional(propagation = Propagation.MANDATORY)
  void created(Incident incident, AppUser actor) {
    save(incident, 1, RevisionKind.CREATED, "", IncidentSnapshot.of(incident), actor);
  }

  /**
   * Zaczyna historię od nowa bieżącą treścią. Używa tego centrala, gdy z incydentu informatora
   * zniknęły szczegóły.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  void restart(Incident incident) {
    revisions.deleteByIncidentId(incident.getId());
    save(incident, 1, RevisionKind.BASELINE, "", IncidentSnapshot.of(incident), null);
  }

  /**
   * Zapisuje rewizję, jeśli treść różni się od ostatniej. Wywołujący trzyma blokadę incydentu, więc
   * numery się nie powtarzają.
   *
   * @return czy coś się zmieniło
   */
  @Transactional(propagation = Propagation.MANDATORY)
  boolean changed(Incident incident, AppUser actor) {
    IncidentRevision last =
        revisions.findFirstByIncidentIdOrderByNumberDesc(incident.getId()).orElseThrow();
    IncidentSnapshot now = IncidentSnapshot.of(incident);
    Set<RevisionField> fields = now.changesSince(parse(last));
    if (fields.isEmpty()) {
      return false;
    }
    String names = fields.stream().map(Enum::name).collect(Collectors.joining(","));
    save(incident, last.getNumber() + 1, RevisionKind.CHANGED, names, now, actor);
    return true;
  }

  /**
   * Usuwa treść pól ze wszystkich rewizji i zapisuje, że to zrobiono. Wywołujący usunął ją już z
   * incydentu i trzyma jego blokadę.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  void erased(Incident incident, Set<ErasableField> fields, AppUser actor) {
    int last = 0;
    for (IncidentRevision revision : revisions.findByIncidentId(incident.getId())) {
      revision.replaceSnapshot(json.writeValueAsString(parse(revision).without(fields)));
      last = Math.max(last, revision.getNumber());
    }
    String names =
        fields.stream()
            .map(f -> f.revisionField().name())
            .distinct()
            .collect(Collectors.joining(","));
    save(incident, last + 1, RevisionKind.ERASED, names, IncidentSnapshot.of(incident), actor);
  }

  private void save(
      Incident incident,
      int number,
      RevisionKind kind,
      String fields,
      IncidentSnapshot content,
      AppUser actor) {
    revisions.save(
        new IncidentRevision(
            incident,
            number,
            kind,
            fields,
            json.writeValueAsString(content),
            actor,
            clock.instant()));
  }

  private Optional<IncidentSnapshot> content(Incident incident, int number) {
    return revisions.findByIncidentIdAndNumber(incident.getId(), number).map(this::parse);
  }

  private IncidentSnapshot parse(IncidentRevision revision) {
    return json.readValue(revision.getSnapshot(), IncidentSnapshot.class);
  }
}
