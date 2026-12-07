package pl.koder95.incydentariusz.organization;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** Dostęp do zastrzeżonych slugów. */
public interface ReservedSlugRepository extends JpaRepository<ReservedSlug, String> {

  List<ReservedSlug> findAllByOrderBySlugAsc();
}
