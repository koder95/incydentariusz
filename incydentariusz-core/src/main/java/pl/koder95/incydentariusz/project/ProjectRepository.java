package pl.koder95.incydentariusz.project;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import pl.koder95.incydentariusz.organization.Organization;

/** Dostęp do projektów. */
public interface ProjectRepository extends JpaRepository<Project, Long> {

  Optional<Project> findByOrganizationAndSlug(Organization organization, String slug);

  boolean existsByOrganizationAndSlug(Organization organization, String slug);

  List<Project> findByOrganizationOrderByNameAsc(Organization organization);
}
