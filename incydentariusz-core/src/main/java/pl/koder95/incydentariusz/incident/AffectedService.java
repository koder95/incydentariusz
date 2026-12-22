package pl.koder95.incydentariusz.incident;

import java.time.Clock;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.user.AppUser;

/**
 * Potwierdzanie przez organizację, że dotknął jej cudzy incydent (R-INC-10). Kto może decydować,
 * sprawdza warstwa web przez {@code AccessPolicy.canDecideAffected}.
 */
@Service
@Transactional
public class AffectedService {

  private final IncidentAffectedRepository affected;
  private final IncidentService incidents;
  private final Clock clock;

  AffectedService(IncidentAffectedRepository affected, IncidentService incidents, Clock clock) {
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
   * Potwierdza albo odrzuca wskazanie. Decyzję można później zmienić.
   *
   * @param organization wskazana organizacja
   * @param id wskazanie
   * @param confirmed czy organizacja potwierdza
   * @param actor osoba decydująca
   * @throws ResourceNotFoundException gdy organizacja nie ma takiego (widocznego) wskazania
   */
  public void decide(Organization organization, long id, boolean confirmed, AppUser actor) {
    String publicId =
        affected.incidentOf(id, organization.getId()).orElseThrow(AffectedService::missing);
    Incident incident = incidents.lock(IncidentId.parse(publicId));
    // Zespół mógł w międzyczasie usunąć wskazanie albo ukryć szczegóły.
    if (affected.incidentOf(id, organization.getId()).isEmpty()) {
      throw missing();
    }
    IncidentAffected item =
        incident.getAffected().stream()
            .filter(a -> a.getId().equals(id))
            .findFirst()
            .orElseThrow(AffectedService::missing);
    boolean wasPublic = item.isConfirmed();
    item.decide(confirmed, actor, clock.instant());
    if (wasPublic != confirmed) {
      incident.touch(clock.instant());
    }
  }

  private static ResourceNotFoundException missing() {
    return new ResourceNotFoundException("Nie ma takiego wskazania.");
  }
}
