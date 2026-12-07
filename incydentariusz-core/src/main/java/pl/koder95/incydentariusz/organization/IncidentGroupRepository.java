package pl.koder95.incydentariusz.organization;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Dostęp do grup incydentów. */
public interface IncidentGroupRepository extends JpaRepository<IncidentGroup, Long> {

  Optional<IncidentGroup> findByOrganizationAndSlug(Organization organization, String slug);

  boolean existsByOrganizationAndSlug(Organization organization, String slug);

  List<IncidentGroup> findByOrganizationOrderBySlugAsc(Organization organization);
}
