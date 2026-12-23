package pl.koder95.incydentariusz.taxonomy;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Dostęp do słownika kategorii. */
public interface CategoryRepository extends JpaRepository<Category, Long> {

  List<Category> findBySlugIn(Collection<String> slugs);

  Optional<Category> findBySlug(String slug);

  boolean existsByParent(Category parent);
}
