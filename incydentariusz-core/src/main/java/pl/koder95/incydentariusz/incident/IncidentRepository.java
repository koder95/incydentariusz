package pl.koder95.incydentariusz.incident;

import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import pl.koder95.incydentariusz.organization.IncidentGroup;
import pl.koder95.incydentariusz.organization.Organization;

/** Dostęp do incydentów. */
public interface IncidentRepository
    extends JpaRepository<Incident, Long>, JpaSpecificationExecutor<Incident> {

  @EntityGraph(attributePaths = {"ownerOrganization", "group", "project", "categories"})
  Optional<Incident> findByPublicId(String publicId);

  @Override
  @EntityGraph(attributePaths = {"ownerOrganization", "group", "project"})
  Page<Incident> findAll(Specification<Incident> spec, Pageable pageable);

  boolean existsByOwnerOrganization(Organization organization);

  boolean existsByGroup(IncidentGroup group);
}
