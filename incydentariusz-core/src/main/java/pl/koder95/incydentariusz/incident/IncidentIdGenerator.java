package pl.koder95.incydentariusz.incident;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.organization.IncidentGroup;

/**
 * Nadaje kolejne numery incydentów w obrębie organizacji, grupy i roku.
 *
 * <p>Licznik w tabeli {@code incident_counter} jest zwiększany jednym poleceniem {@code INSERT … ON
 * CONFLICT DO UPDATE … RETURNING}. Blokada wiersza trwa do końca transakcji tworzenia incydentu,
 * więc równoległe zgłoszenia dostają kolejne numery bez powtórzeń. Jeśli transakcja się wycofa,
 * licznik też wraca, więc numer nie przepada.
 */
@Component
class IncidentIdGenerator {

  private final JdbcClient jdbc;

  IncidentIdGenerator(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /**
   * Rezerwuje następny identyfikator w grupie.
   *
   * @param group grupa incydentów (wraz z organizacją)
   * @param year rok utworzenia incydentu
   * @return nowy identyfikator
   */
  @Transactional(propagation = Propagation.MANDATORY)
  IncidentId next(IncidentGroup group, int year) {
    int number =
        jdbc.sql(
                """
                insert into incident_counter (organization_id, group_id, year, last_value)
                values (:organization, :group, :year, 1)
                on conflict (organization_id, group_id, year)
                do update set last_value = incident_counter.last_value + 1
                returning last_value
                """)
            .param("organization", group.getOrganization().getId())
            .param("group", group.getId())
            .param("year", year)
            .query(Integer.class)
            .single();
    return new IncidentId(group.getOrganization().getSlug(), group.getSlug(), year, number);
  }
}
