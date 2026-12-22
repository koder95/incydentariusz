package pl.koder95.incydentariusz.incident;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

/** Wpisy osi czasu. */
interface TimelineEntryRepository extends JpaRepository<TimelineEntry, Long> {

  @EntityGraph(attributePaths = "author")
  List<TimelineEntry> findByIncidentIdOrderByOccurredAtAscIdAsc(Long incidentId);

  Optional<TimelineEntry> findByIdAndIncidentId(Long id, Long incidentId);
}
