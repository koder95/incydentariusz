package pl.koder95.incydentariusz.federation;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.organization.Organization;

/**
 * Organizacje przypisane w centrali do informatorów. Numery ich incydentów nadaje informator, więc
 * centrala nie nadaje ich sama (R-FED-3, R-FED-8). U informatora przypisań nie ma.
 */
@Component
public class AssignedOrganizations {

  private final JdbcClient jdbc;
  private final IncydentariuszProperties properties;

  AssignedOrganizations(JdbcClient jdbc, IncydentariuszProperties properties) {
    this.jdbc = jdbc;
    this.properties = properties;
  }

  /** Identyfikatory wszystkich przypisanych organizacji. */
  @Transactional(readOnly = true)
  public Set<Long> ids() {
    if (!properties.isCentral()) {
      return Set.of();
    }
    return new HashSet<>(
        jdbc.sql("select organization_id from informant_organization").query(Long.class).list());
  }

  /** Numer {@code INF-NNNN} informatora prowadzącego organizację; tylko dla administracji. */
  @Transactional(readOnly = true)
  public Optional<String> informantOf(Organization organization) {
    if (!properties.isCentral()) {
      return Optional.empty();
    }
    return jdbc.sql(
            """
            select i.number from informant_organization a join informant i on i.id = a.informant_id
            where a.organization_id = :organization
            """)
        .param("organization", organization.getId())
        .query(Integer.class)
        .optional()
        .map(Informant::code);
  }

  /**
   * Sprawdza, czy ta instancja nadaje numery incydentom organizacji. Blokada wiersza organizacji
   * trwa do końca transakcji, więc równoczesne przypisanie poczeka na zapis incydentu.
   *
   * @throws RuleViolationException gdy organizację prowadzi informator; komunikat trafia do zespołu
   *     organizacji, więc nie zdradza którego (R-ROLE-6)
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void requireLocal(Organization organization) {
    if (!properties.isCentral()) {
      return;
    }
    jdbc.sql("select id from organization where id = :id for share")
        .param("id", organization.getId())
        .query(Long.class)
        .single();
    if (informantOf(organization).isPresent()) {
      throw new RuleViolationException(
          "Incydenty organizacji %s prowadzi inna instancja serwisu, więc nie można ich tu zgłosić."
              .formatted(organization.getCode()));
    }
  }
}
