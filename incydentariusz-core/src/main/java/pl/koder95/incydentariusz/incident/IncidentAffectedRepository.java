package pl.koder95.incydentariusz.incident;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Wskazania podmiotów, z perspektywy wskazanej organizacji. */
interface IncidentAffectedRepository extends JpaRepository<IncidentAffected, Long> {

  /** Warunek jawności: szkic i ukryte szczegóły nie zdradzają się prośbą o potwierdzenie. */
  String VISIBLE =
      " a.organization.id = :organizationId and i.ownerOrganization.id <> :organizationId"
          + " and i.status <> pl.koder95.incydentariusz.incident.IncidentStatus.DRAFT"
          + " and i.detailsHidden = false and i.blockedAt is null";

  @Query(
      "select a from IncidentAffected a join fetch a.incident i join fetch i.ownerOrganization"
          + " join fetch a.organization left join fetch a.project left join fetch a.decidedBy where"
          + VISIBLE
          + " order by i.detectedAt desc, a.id desc")
  List<IncidentAffected> visibleTo(@Param("organizationId") Long organizationId);

  @Query(
      "select count(a) from IncidentAffected a join a.incident i where"
          + VISIBLE
          + " and a.status = pl.koder95.incydentariusz.incident.AffectedStatus.PENDING")
  long countPending(@Param("organizationId") Long organizationId);

  @Query(
      "select i.publicId from IncidentAffected a join a.incident i where a.id = :id and" + VISIBLE)
  Optional<String> incidentOf(@Param("id") Long id, @Param("organizationId") Long organizationId);

  /** Powiązania z obcymi organizacjami w opublikowanych incydentach; wnioski o ukrycie najpierw. */
  @Query(
      "select a from IncidentAffected a join fetch a.incident i join fetch i.ownerOrganization"
          + " join fetch a.organization left join fetch a.project left join fetch a.decidedBy where"
          + FOREIGN
          + " order by case when a.hideRequest ="
          + " pl.koder95.incydentariusz.incident.HideRequest.PENDING then 0 else 1 end, a.id desc")
  List<IncidentAffected> foreign(Limit limit);

  @Query(
      "select count(a) from IncidentAffected a join a.incident i where"
          + FOREIGN
          + " and a.hideRequest = pl.koder95.incydentariusz.incident.HideRequest.PENDING")
  long countHideRequests();

  @Query(
      "select i.publicId from IncidentAffected a join a.incident i where a.id = :id and" + FOREIGN)
  Optional<String> foreignIncidentOf(@Param("id") Long id);

  String FOREIGN =
      " i.ownerOrganization.id <> a.organization.id"
          + " and i.status <> pl.koder95.incydentariusz.incident.IncidentStatus.DRAFT";
}
