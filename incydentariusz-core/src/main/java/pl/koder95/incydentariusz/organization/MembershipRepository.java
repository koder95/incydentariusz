package pl.koder95.incydentariusz.organization;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

/** Dostęp do członkostw w organizacjach. */
public interface MembershipRepository extends JpaRepository<Membership, Long> {

  Optional<Membership> findByOrganizationIdAndUserId(Long organizationId, Long userId);

  @EntityGraph(attributePaths = "user")
  List<Membership> findByOrganizationIdOrderByUserDisplayNameAsc(Long organizationId);

  @EntityGraph(attributePaths = "organization")
  List<Membership> findByUserId(Long userId);

  long countByOrganizationIdAndRole(Long organizationId, MemberRole role);
}
