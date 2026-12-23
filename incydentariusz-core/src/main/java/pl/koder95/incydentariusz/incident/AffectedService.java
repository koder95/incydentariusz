package pl.koder95.incydentariusz.incident;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.data.domain.Limit;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.user.AppUser;

/**
 * Potwierdzanie przez organizację, że dotknął jej cudzy incydent (R-INC-10), i rozstrzyganie o
 * takich powiązaniach przez centralę (R-INC-12). Kto może decydować, sprawdza warstwa web przez
 * {@code AccessPolicy.canDecideAffected}.
 */
@Service
@Transactional
public class AffectedService {

  /** Największa długość uzasadnienia wniosku. */
  public static final int MAX_REASON_LENGTH = 500;

  private static final Limit MODERATION_LIMIT = Limit.of(200);

  private final IncidentAffectedRepository affected;
  private final IncidentService incidents;
  private final Clock clock;
  private final RevisionService revisions;
  private final IncydentariuszProperties properties;
  private final JdbcClient jdbc;

  AffectedService(
      IncidentAffectedRepository affected,
      IncidentService incidents,
      Clock clock,
      RevisionService revisions,
      IncydentariuszProperties properties,
      JdbcClient jdbc) {
    this.jdbc = jdbc;
    this.revisions = revisions;
    this.properties = properties;
    this.affected = affected;
    this.incidents = incidents;
    this.clock = clock;
  }

  /** Wskazania organizacji i jej projektów w opublikowanych incydentach o jawnych szczegółach. */
  @Transactional(readOnly = true)
  public List<IncidentAffected> of(Organization organization) {
    return affected.visibleTo(organization.getId());
  }

  /** Liczba wskazań czekających na decyzję organizacji. */
  @Transactional(readOnly = true)
  public long pending(Organization organization) {
    return affected.countPending(organization.getId());
  }

  /**
   * Potwierdza albo odrzuca wskazanie w imieniu organizacji. W centrali potwierdzenie jest
   * ostateczne, a organizacja może potem tylko wnioskować o ukrycie. U informatora decyzję można
   * zmienić, dopóki centrala nie potwierdzi powiązania.
   *
   * @param organization wskazana organizacja
   * @param id wskazanie
   * @param confirmed czy organizacja potwierdza
   * @param actor osoba decydująca
   * @throws ResourceNotFoundException gdy organizacja nie ma takiego (widocznego) wskazania
   * @throws RuleViolationException gdy centrala prowadzi już potwierdzone powiązanie
   */
  public void decide(Organization organization, long id, boolean confirmed, AppUser actor) {
    IncidentAffected item = lock(id, () -> affected.incidentOf(id, organization.getId()));
    if (item.isConfirmed() && !confirmed && !canWithdraw(item)) {
      throw new RuleViolationException(
          "Potwierdzonego powiązania nie można odrzucić. Możesz wnioskować o jego ukrycie.");
    }
    change(item, () -> item.decide(confirmed, actor, clock.instant()));
  }

  /**
   * Składa wniosek do centrali o ukrycie powiązania, także potwierdzonego.
   *
   * @param reason uzasadnienie; opcjonalne, do 500 znaków
   * @throws RuleViolationException gdy powiązanie jest już ukryte, odrzucone albo ma wniosek
   */
  public void requestHide(Organization organization, long id, String reason) {
    IncidentAffected item = lock(id, () -> affected.incidentOf(id, organization.getId()));
    if (!isInCentral(item)) {
      throw missing();
    }
    if (!canRequestHide(item)) {
      throw new RuleViolationException(
          "To powiązanie jest już niewidoczne albo ma wniosek o ukrycie.");
    }
    String text = reason == null || reason.isBlank() ? null : reason.strip();
    if (text != null && text.length() > MAX_REASON_LENGTH) {
      throw new RuleViolationException(
          "Uzasadnienie może mieć najwyżej " + MAX_REASON_LENGTH + " znaków.");
    }
    item.requestHide(text, clock.instant());
  }

  /** Czy organizacja może wnioskować o ukrycie powiązania. */
  public boolean canRequestHide(IncidentAffected item) {
    return isInCentral(item)
        && !item.isHidden()
        && item.getStatus() != AffectedStatus.REJECTED
        && item.getHideRequest() != HideRequest.PENDING;
  }

  /** Czy organizacja może jeszcze wycofać swoje potwierdzenie. */
  public boolean canWithdraw(IncidentAffected item) {
    return item.isConfirmed() && !properties.isCentral() && !item.isCentralConfirmed();
  }

  /** Centrala prowadzi wszystkie swoje powiązania, a u informatora te, które jej wysłano. */
  private boolean isInCentral(IncidentAffected item) {
    return properties.isCentral() || item.isInCentral();
  }

  /**
   * Stosuje u informatora decyzję centrali (R-FED-10). Powiązanie nieznane tej instancji jest
   * pomijane: zespół mógł je w międzyczasie usunąć.
   */
  public void apply(AffectedRuling ruling) {
    if (properties.isCentral()) {
      throw new IllegalStateException("Centrala sama rozstrzyga o powiązaniach.");
    }
    Optional<IncidentId> id =
        IncidentId.tryParse(ruling.incident()).filter(i -> incidents.find(i).isPresent());
    if (id.isEmpty()) {
      return;
    }
    Incident incident = incidents.lock(id.get());
    Long owner = incident.getOwnerOrganization().getId();
    Optional<IncidentAffected> found =
        incident.getAffected().stream()
            .filter(a -> !a.getOrganization().getId().equals(owner))
            .filter(a -> a.getReference().equals(ruling.reference()))
            .findFirst();
    if (found.isEmpty()) {
      return;
    }
    if (ruling.state() == AffectedRuling.State.SEVERED) {
      sever(found.get(), null);
    } else {
      change(found.get(), () -> found.get().follow(ruling, clock.instant()));
    }
  }

  private void sever(IncidentAffected item, AppUser actor) {
    Incident incident = item.getIncident();
    boolean wasPublic = item.isPublic();
    incident.removeAffected(item);
    // Powiązanie jest częścią treści, więc zespół zobaczy w historii, kto je zerwał.
    revisions.changed(incident, actor);
    if (wasPublic) {
      incident.touch(clock.instant());
    }
  }

  /** Czy ta instancja jest centralą, która rozstrzyga o powiązaniach. */
  public boolean isModerated() {
    return properties.isCentral();
  }

  /** Najnowsze powiązania z obcymi organizacjami dla centrali; wnioski o ukrycie najpierw. */
  @Transactional(readOnly = true)
  public List<IncidentAffected> forModeration() {
    requireCentral();
    return affected.foreign(MODERATION_LIMIT);
  }

  /** Liczba wniosków o ukrycie czekających na decyzję centrali. */
  @Transactional(readOnly = true)
  public long hideRequests() {
    return affected.countHideRequests();
  }

  /**
   * Wykonuje decyzję centrali.
   *
   * @throws ResourceNotFoundException gdy nie ma takiego powiązania albo to nie centrala
   * @throws RuleViolationException gdy nie ma wniosku, któremu można odmówić
   */
  public void moderate(long id, AffectedDecision decision, AppUser actor) {
    requireCentral();
    IncidentAffected item = lock(id, () -> affected.foreignIncidentOf(id));
    switch (decision) {
      case CONFIRM -> change(item, () -> item.decide(true, actor, clock.instant()));
      case HIDE -> change(item, () -> item.hide(true));
      case SHOW -> change(item, () -> item.hide(false));
      case DECLINE_HIDE -> {
        if (item.getHideRequest() != HideRequest.PENDING) {
          throw new RuleViolationException("To powiązanie nie ma wniosku o ukrycie.");
        }
        item.declineHide();
      }
      case SEVER -> {
        if (item.getIncident().isReceived()) {
          // Informator dowie się przy synchronizacji; do tego czasu nie może go przywrócić.
          jdbc.sql(
                  """
                  insert into severed_affected (incident_id, reference) values (:id, :reference)
                  on conflict do nothing
                  """)
              .param("id", item.getIncident().getId())
              .param("reference", item.getReference())
              .update();
        }
        sever(item, actor);
      }
    }
  }

  /** Data aktualizacji jest publiczna, więc zmienia się tylko razem z publiczną treścią. */
  private void change(IncidentAffected item, Runnable operation) {
    boolean before = item.isPublic();
    operation.run();
    if (item.isPublic() != before) {
      item.getIncident().touch(clock.instant());
    }
  }

  private IncidentAffected lock(long id, Supplier<Optional<String>> incidentId) {
    Incident incident =
        incidents.lock(IncidentId.parse(incidentId.get().orElseThrow(AffectedService::missing)));
    // Zespół mógł w międzyczasie usunąć wskazanie albo ukryć szczegóły.
    if (incidentId.get().isEmpty()) {
      throw missing();
    }
    return incident.getAffected().stream()
        .filter(a -> a.getId().equals(id))
        .findFirst()
        .orElseThrow(AffectedService::missing);
  }

  private void requireCentral() {
    if (!properties.isCentral()) {
      throw missing();
    }
  }

  private static ResourceNotFoundException missing() {
    return new ResourceNotFoundException("Nie ma takiego wskazania.");
  }
}
