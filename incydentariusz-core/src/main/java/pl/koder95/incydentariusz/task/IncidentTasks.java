package pl.koder95.incydentariusz.task;

import java.util.List;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.incident.Severity;

/**
 * Incydent w „Moich zadaniach” z nieodhaczonymi krokami zadań przypisanych do danej osoby.
 *
 * @param checklists zadania z samymi nieodhaczonymi krokami
 */
public record IncidentTasks(
    String publicId,
    String title,
    Severity severity,
    IncidentStatus status,
    String organization,
    List<Checklist> checklists) {}
