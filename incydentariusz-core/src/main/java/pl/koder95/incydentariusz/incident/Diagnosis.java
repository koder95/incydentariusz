package pl.koder95.incydentariusz.incident;

import java.util.List;

/**
 * Diagnoza incydentu. Należy do szczegółów, które organizacja może ukryć (R-INC-8).
 *
 * @param timeline oś czasu od najdawniejszych zdarzeń
 * @param iocs wskaźniki kompromitacji
 * @param references źródła w kolejności dodania
 */
public record Diagnosis(
    List<TimelineEntry> timeline, List<IncidentIoc> iocs, List<IncidentReference> references) {}
