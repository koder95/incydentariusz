package pl.koder95.incydentariusz.incident;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Źródła incydentów. */
interface IncidentReferenceRepository extends JpaRepository<IncidentReference, Long> {

  List<IncidentReference> findByIncidentIdOrderByIdAsc(Long incidentId);

  Optional<IncidentReference> findByIdAndIncidentId(Long id, Long incidentId);
}
