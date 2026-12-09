package pl.koder95.incydentariusz.incident;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.organization.Organization;

/** Liczby opublikowanych incydentów (bez szkiców) do list i statystyk. */
@Service
@Transactional(readOnly = true)
public class IncidentStatistics {

  private static final IncidentStatus HIDDEN = IncidentStatus.DRAFT;

  private final IncidentRepository incidents;

  IncidentStatistics(IncidentRepository incidents) {
    this.incidents = incidents;
  }

  /**
   * Liczba incydentów w każdej organizacji.
   *
   * @return identyfikator organizacji → liczba; organizacje bez incydentów są pominięte
   */
  public Map<Long, Long> perOrganization() {
    return toMap(incidents.countPerOrganization(HIDDEN));
  }

  /**
   * Liczba incydentów w każdej grupie organizacji.
   *
   * @param organization organizacja
   * @return identyfikator grupy → liczba; grupy bez incydentów są pominięte
   */
  public Map<Long, Long> perGroup(Organization organization) {
    return toMap(incidents.countPerGroup(organization, HIDDEN));
  }

  /**
   * Liczba incydentów w każdym projekcie organizacji.
   *
   * @param organization organizacja
   * @return identyfikator projektu → liczba; projekty bez incydentów są pominięte
   */
  public Map<Long, Long> perProject(Organization organization) {
    return toMap(incidents.countPerProject(organization, HIDDEN));
  }

  /**
   * Liczba incydentów dla każdej ważności, od krytycznej.
   *
   * @return ważność → liczba, także dla ważności bez incydentów
   */
  public Map<Severity, Long> perSeverity() {
    Map<Severity, Long> counts = new EnumMap<>(Severity.class);
    for (Severity severity : Severity.values()) {
      counts.put(severity, 0L);
    }
    for (Object[] row : incidents.countPerSeverity(HIDDEN)) {
      counts.put((Severity) row[0], (Long) row[1]);
    }
    return counts;
  }

  private static Map<Long, Long> toMap(List<Object[]> rows) {
    Map<Long, Long> counts = new HashMap<>();
    for (Object[] row : rows) {
      counts.put((Long) row[0], (Long) row[1]);
    }
    return counts;
  }
}
