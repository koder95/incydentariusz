package pl.koder95.incydentariusz.organization;

import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

/** Dostęp do zastrzeżonych slugów. */
public interface ReservedSlugRepository extends JpaRepository<ReservedSlug, String> {

  @EntityGraph(attributePaths = "owner")
  List<ReservedSlug> findAllByOrderBySlugAsc();
}
