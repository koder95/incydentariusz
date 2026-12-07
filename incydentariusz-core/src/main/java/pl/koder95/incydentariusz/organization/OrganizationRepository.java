package pl.koder95.incydentariusz.organization;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Dostęp do organizacji. */
public interface OrganizationRepository extends JpaRepository<Organization, Long> {

  Optional<Organization> findBySlug(String slug);

  boolean existsBySlug(String slug);

  List<Organization> findAllByOrderByNameAsc();
}
