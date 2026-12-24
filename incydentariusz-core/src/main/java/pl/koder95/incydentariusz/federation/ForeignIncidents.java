package pl.koder95.incydentariusz.federation;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.access.AccessPolicy;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentAffected;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.incident.IncidentQuery;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.taxonomy.Category;

/**
 * Strona centrali: incydenty, których pytający informator nie prowadzi. Własne ma u siebie, więc
 * tutaj są pomijane.
 */
@Service
@Transactional(readOnly = true)
public class ForeignIncidents {

  static final int PAGE_SIZE = 20;

  private final IncidentService incidents;
  private final IncidentReception reception;
  private final IncidentMessages messages;
  private final AccessPolicy access;
  private final JdbcClient jdbc;

  ForeignIncidents(
      IncidentService incidents,
      IncidentReception reception,
      IncidentMessages messages,
      AccessPolicy access,
      JdbcClient jdbc) {
    this.incidents = incidents;
    this.reception = reception;
    this.messages = messages;
    this.access = access;
    this.jdbc = jdbc;
  }

  /**
   * Wyszukuje cudze incydenty.
   *
   * @param query kryteria w zakresie gościa
   */
  public ForeignIncident.Page search(Informant informant, IncidentQuery.Builder query, int page) {
    Own own = own(informant);
    org.springframework.data.domain.Page<Incident> found =
        incidents.search(
            query.excluding(own.organizations(), own.incidents()).build(),
            PageRequest.of(page, PAGE_SIZE));
    Map<Long, String> sources = sources(found.map(Incident::getId).getContent());
    return new ForeignIncident.Page(
        found
            .map(i ->
                new ForeignIncident.Row(
                    i.getPublicId(),
                    sources.get(i.getId()),
                    i.getTitle(),
                    i.getSeverity(),
                    i.getStatus(),
                    i.getOwnerOrganization().getName(),
                    i.getGroup().getName(),
                    i.getDetectedAt(),
                    i.isDetectedDateOnly()))
            .getContent(),
        found.getNumber(),
        found.getSize(),
        found.getTotalElements());
  }

  /** Cudzy incydent; pusty wynik także dla szkicu i własnego incydentu informatora. */
  public Optional<ForeignIncident> find(Informant informant, IncidentId id) {
    Own own = own(informant);
    return incidents
        .find(id)
        .filter(i -> access.canView(null, i))
        .filter(i -> !own.organizations().contains(i.getOwnerOrganization().getId()))
        .filter(i -> !own.incidents().contains(i.getId()))
        .map(i ->
            new ForeignIncident(
                i.getPublicId(),
                reception.source(i).map(IncidentReception.Source::informant).orElse(null),
                i.getOwnerOrganization().getName(),
                i.getCategories().stream().map(Category::getName).sorted().toList(),
                access.canSeeDetails(null, i)
                    ? i.getAffected().stream()
                        .filter(IncidentAffected::isPublic)
                        .map(IncidentAffected::getName)
                        .sorted()
                        .toList()
                    : List.of(),
                messages.forGuest(i)));
  }

  /** Organizacje informatora i odebrane od niego incydenty organizacji już nieprzypisanych. */
  private record Own(Set<Long> organizations, Set<Long> incidents) {}

  private Own own(Informant informant) {
    return new Own(
        new HashSet<>(
            jdbc.sql("select organization_id from informant_organization where informant_id = :id")
                .param("id", informant.getId())
                .query(Long.class)
                .list()),
        new HashSet<>(
            jdbc.sql(
                    """
                    select r.incident_id from received_incident r
                    join incident i on i.id = r.incident_id
                    where r.informant_id = :id and not exists (
                      select 1 from informant_organization a where a.informant_id = r.informant_id
                        and a.organization_id = i.owner_organization_id)
                    """)
                .param("id", informant.getId())
                .query(Long.class)
                .list()));
  }

  private Map<Long, String> sources(List<Long> ids) {
    Map<Long, String> sources = new HashMap<>();
    if (!ids.isEmpty()) {
      jdbc.sql(
              """
              select r.incident_id, i.number from received_incident r
              join informant i on i.id = r.informant_id where r.incident_id in (:ids)
              """)
          .param("ids", ids)
          .query(rs -> {
            sources.put(rs.getLong(1), Informant.code(rs.getInt(2)));
          });
    }
    return sources;
  }
}
