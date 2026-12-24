package pl.koder95.incydentariusz.incident;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Rewizje incydentów. */
interface IncidentRevisionRepository extends JpaRepository<IncidentRevision, Long> {

  Optional<IncidentRevision> findFirstByIncidentIdOrderByNumberDesc(Long incidentId);

  @Modifying(flushAutomatically = true)
  @Query("delete from IncidentRevision r where r.incident.id = :incidentId")
  void deleteByIncidentId(@Param("incidentId") Long incidentId);

  Optional<IncidentRevision> findByIncidentIdAndNumber(Long incidentId, int number);

  @Query(
      """
      select new pl.koder95.incydentariusz.incident.RevisionEntry(
        r.number, r.kind, r.changedFields, r.status, r.detailsHidden, a.displayName, r.createdAt)
      from IncidentRevision r left join r.author a
      where r.incident.id = :incidentId
      order by r.number desc
      """)
  List<RevisionEntry> entries(@Param("incidentId") Long incidentId, Limit limit);

  java.util.List<IncidentRevision> findByIncidentId(Long incidentId);

  @Query(
      """
      select new pl.koder95.incydentariusz.incident.RevisionEntry(
        r.number, r.kind, r.changedFields, r.status, r.detailsHidden, a.displayName, r.createdAt)
      from IncidentRevision r left join r.author a
      where r.incident.id = :incidentId and r.number = :number
      """)
  Optional<RevisionEntry> entry(@Param("incidentId") Long incidentId, @Param("number") int number);

  /** Zmiany, które były publiczne w chwili zapisu; bez samego odsłonięcia i wskazania podmiotów. */
  @Query(
      """
      select new pl.koder95.incydentariusz.incident.RevisionEntry(
        r.number, r.kind, r.changedFields, r.status, r.detailsHidden, a.displayName, r.createdAt)
      from IncidentRevision r left join r.author a
      where r.incident.id = :incidentId
        and r.kind = pl.koder95.incydentariusz.incident.RevisionKind.CHANGED
        and r.status <> pl.koder95.incydentariusz.incident.IncidentStatus.DRAFT
        and r.detailsHidden = false and r.changedFields not in ('VISIBILITY', 'AFFECTED', 'AFFECTED,VISIBILITY')
      order by r.number desc
      """)
  List<RevisionEntry> publicEntries(@Param("incidentId") Long incidentId, Limit limit);
}
