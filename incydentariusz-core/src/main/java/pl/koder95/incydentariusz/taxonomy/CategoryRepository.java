package pl.koder95.incydentariusz.taxonomy;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** Dostęp do słownika kategorii (na razie tylko do odczytu; wpisy pochodzą z Liquibase). */
public interface CategoryRepository extends JpaRepository<Category, Long> {

  List<Category> findBySlugIn(Collection<String> slugs);

  List<Category> findAllByOrderByNameAsc();
}
