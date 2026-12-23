package pl.koder95.incydentariusz.federation;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

/** Dostęp do rejestru informatorów. */
interface InformantRepository extends JpaRepository<Informant, Long> {

  @EntityGraph(attributePaths = {"operator", "organizations"})
  List<Informant> findAllByOrderByNumberAsc();

  @EntityGraph(attributePaths = {"operator", "organizations"})
  List<Informant> findByOperatorIdOrderByNumberAsc(Long operatorId);

  @EntityGraph(attributePaths = {"operator", "organizations"})
  Optional<Informant> findByNumber(int number);

  @EntityGraph(attributePaths = {"operator", "organizations"})
  Optional<Informant> findByTokenHash(String tokenHash);
}
