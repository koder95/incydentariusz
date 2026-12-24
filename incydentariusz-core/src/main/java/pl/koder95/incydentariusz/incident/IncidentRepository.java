package pl.koder95.incydentariusz.incident;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pl.koder95.incydentariusz.organization.IncidentGroup;
import pl.koder95.incydentariusz.organization.Organization;

/** Dostęp do incydentów. */
public interface IncidentRepository
    extends JpaRepository<Incident, Long>, JpaSpecificationExecutor<Incident> {

  @EntityGraph(
      attributePaths = {
        "ownerOrganization",
        "group",
        "project",
        "categories",
        "author",
        "affected",
        "affected.organization",
        "affected.project"
      })
  Optional<Incident> findByPublicId(String publicId);

  @Override
  @EntityGraph(attributePaths = {"ownerOrganization", "group", "project", "author"})
  Page<Incident> findAll(Specification<Incident> spec, Pageable pageable);

  /** Czy do incydentu podpięto co najmniej jedno CWE. */
  @Query(
      "select count(v) > 0 from IncidentVulnerability v"
          + " where v.incident.id = :incidentId and v.cwe is not null")
  boolean hasWeakness(@Param("incidentId") Long incidentId);

  boolean existsByPublicId(String publicId);

  boolean existsByOwnerOrganization(Organization organization);

  boolean existsByGroup(IncidentGroup group);

  /**
   * Liczba incydentów (bez wskazanego statusu i zablokowanych) w każdej organizacji: pary [id
   * organizacji, liczba].
   */
  @Query(
      "select i.ownerOrganization.id, count(i) from Incident i where i.status <> :excluded and i.blockedAt is null"
          + " group by i.ownerOrganization.id")
  List<Object[]> countPerOrganization(@Param("excluded") IncidentStatus excluded);

  /**
   * Liczba incydentów (bez wskazanego statusu i zablokowanych) w grupach organizacji: [id grupy,
   * liczba].
   */
  @Query(
      "select i.group.id, count(i) from Incident i where i.ownerOrganization = :organization"
          + " and i.status <> :excluded and i.blockedAt is null"
          + " group by i.group.id")
  List<Object[]> countPerGroup(
      @Param("organization") Organization organization, @Param("excluded") IncidentStatus excluded);

  /**
   * Liczba incydentów (bez wskazanego statusu i zablokowanych) w projektach organizacji: [id
   * projektu, liczba].
   */
  @Query(
      "select i.project.id, count(i) from Incident i where i.ownerOrganization = :organization"
          + " and i.status <> :excluded and i.blockedAt is null"
          + " and i.project is not null group by i.project.id")
  List<Object[]> countPerProject(
      @Param("organization") Organization organization, @Param("excluded") IncidentStatus excluded);

  /**
   * Liczba incydentów (bez wskazanego statusu i zablokowanych) dla każdej ważności: [ważność,
   * liczba].
   */
  @Query(
      "select i.severity, count(i) from Incident i where i.status <> :excluded and i.blockedAt is null"
          + " group by i.severity")
  List<Object[]> countPerSeverity(@Param("excluded") IncidentStatus excluded);
}
