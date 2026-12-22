package pl.koder95.incydentariusz.incident;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Wskaźniki kompromitacji. */
interface IncidentIocRepository extends JpaRepository<IncidentIoc, Long> {

  List<IncidentIoc> findByIncidentIdOrderByTypeAscValueAsc(Long incidentId);

  Optional<IncidentIoc> findByIncidentIdAndTypeAndValue(
      Long incidentId, IocType type, String value);

  Optional<IncidentIoc> findByIdAndIncidentId(Long id, Long incidentId);
}
