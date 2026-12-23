package pl.koder95.incydentariusz.dependency;

import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Dostęp do zależności projektów. */
interface ProjectDependencyRepository extends JpaRepository<ProjectDependency, Long> {

  /** Zależności projektu z podanym fragmentem nazwy (pusty: wszystkie), w kolejności nazw. */
  @Query(
      """
      select d from ProjectDependency d
      where d.project.id = :projectId and (:text = '' or locate(lower(:text), lower(d.name)) > 0)
      order by lower(d.name), d.version, d.id
      """)
  Page<ProjectDependency> search(
      @Param("projectId") Long projectId, @Param("text") String text, Pageable pageable);

  Optional<ProjectDependency> findByIdAndProjectId(Long id, Long projectId);

  Optional<ProjectDependency> findByProjectIdAndEcosystemAndNameAndVersion(
      Long projectId, DependencyEcosystem ecosystem, String name, String version);
}
