package pl.koder95.incydentariusz.incident;

import java.util.List;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Incydenty powiązane wspólnymi IoC, podmiotami albo kategoriami (R-DIAG-3). Wspólne IoC i
 * dodatkowe podmioty liczą się tylko z incydentów, których szczegóły widzi oglądający: inaczej samo
 * powiązanie zdradzałoby ukryte szczegóły. Dodatkowe podmioty muszą być potwierdzone i nieukryte.
 */
@Service
@Transactional(readOnly = true)
public class RelatedIncidents {

  static final int LIMIT = 5;

  private final JdbcClient jdbc;

  RelatedIncidents(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /**
   * Powiązany incydent.
   *
   * @param publicId identyfikator
   * @param title tytuł
   * @param sharedIocs liczba wspólnych IoC
   * @param sharedParties liczba wspólnych podmiotów
   * @param sharedCategories liczba wspólnych kategorii
   */
  public record Related(
      String publicId, String title, int sharedIocs, int sharedParties, int sharedCategories) {}

  /**
   * Najsilniej powiązane opublikowane incydenty: najpierw wspólne IoC, potem podmioty i kategorie.
   * Sama wspólna organizacja-właściciel nie wystarcza, bo łączyłaby wszystkie jej incydenty.
   *
   * @param incident incydent, którego szczegóły widzi oglądający
   * @param scope czyje ukryte szczegóły widzi oglądający
   */
  public List<Related> of(Incident incident, DetailsScope scope) {
    return jdbc.sql(
            """
            with candidate as (
              select i.id, i.public_id, i.title, i.detected_at, i.owner_organization_id, i.project_id,
                (not i.details_hidden or :all or i.owner_organization_id in (:organizations)) as open
              from incident i
              where i.id <> :id and i.status <> 'DRAFT' and i.blocked_at is null
            ), mine as (
              select a.organization_id, a.project_id, true as extra
              from incident_affected a where a.incident_id = :id and a.status = 'CONFIRMED' and not a.hidden
              union all
              select owner_organization_id, project_id, false from incident where id = :id
            ), theirs as (
              select a.incident_id, a.organization_id, a.project_id, true as extra
              from incident_affected a join candidate c on c.id = a.incident_id and c.open
              where a.status = 'CONFIRMED' and not a.hidden
              union all
              select id, owner_organization_id, project_id, false from candidate
            ), ioc as (
              select o.incident_id, count(*) as n
              from incident_ioc m
              join incident_ioc o on o.value = m.value and o.type = m.type
              join candidate c on c.id = o.incident_id and c.open
              where m.incident_id = :id
              group by o.incident_id
            ), party as (
              select t.incident_id, count(distinct (t.organization_id, t.project_id)) as n
              from mine m
              join theirs t on t.organization_id = m.organization_id
                and (t.project_id = m.project_id
                  or ((m.extra or t.extra) and (t.project_id is null or m.project_id is null)))
              group by t.incident_id
            ), cat as (
              select o.incident_id, count(*) as n
              from incident_category m join incident_category o on o.category_id = m.category_id
              where m.incident_id = :id
              group by o.incident_id
            )
            select c.public_id, c.title, coalesce(ioc.n, 0) as shared_iocs,
              coalesce(party.n, 0) as shared_parties, coalesce(cat.n, 0) as shared_categories
            from candidate c
            left join ioc on ioc.incident_id = c.id
            left join party on party.incident_id = c.id
            left join cat on cat.incident_id = c.id
            where coalesce(ioc.n, party.n, cat.n) is not null
            order by shared_iocs desc, shared_parties desc, shared_categories desc,
              c.detected_at desc, c.id desc
            limit :limit
            """)
        .param("id", incident.getId())
        .param("all", scope.all())
        // Pusta lista w „in” to błąd składni SQL, a identyfikatora -1 nie ma.
        .param(
            "organizations",
            scope.organizationIds().isEmpty() ? Set.of(-1L) : scope.organizationIds())
        .param("limit", LIMIT)
        .query(Related.class)
        .list();
  }
}
