package pl.koder95.incydentariusz.task;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Dostęp do zadań zespołów. */
interface TeamTaskRepository extends JpaRepository<TeamTask, Long> {

  /** Zadania organizacji z krokami i przypisanymi osobami, alfabetycznie. */
  @Query(
      """
      select t from TeamTask t left join fetch t.steps left join fetch t.assignees
      where t.organization.id = :organizationId and t.archived = :archived
      order by lower(t.name), t.id
      """)
  List<TeamTask> findAll(
      @Param("organizationId") Long organizationId, @Param("archived") boolean archived);

  @Query(
      """
      select t from TeamTask t left join fetch t.steps left join fetch t.assignees
      where t.id = :id and t.organization.id = :organizationId
      """)
  Optional<TeamTask> find(@Param("id") Long id, @Param("organizationId") Long organizationId);

  @Query(
      """
      select s.task from TeamTaskStep s
      where s.id = :stepId and s.task.organization.id = :organizationId
      """)
  Optional<TeamTask> findByStep(
      @Param("stepId") Long stepId, @Param("organizationId") Long organizationId);

  long countByOrganizationIdAndArchivedFalse(Long organizationId);

  /** Aktywne zadania przypisane do konta, we wszystkich organizacjach. */
  @Query(
      """
      select t from TeamTask t join fetch t.organization o join t.assignees a
      where a.id = :userId and t.archived = false
      order by lower(o.name), lower(t.name), t.id
      """)
  List<TeamTask> findAssigned(@Param("userId") Long userId);

  @Query(
      "select count(t) > 0 from TeamTask t join t.assignees a"
          + " where a.id = :userId and t.archived = false")
  boolean hasAssigned(@Param("userId") Long userId);
}
