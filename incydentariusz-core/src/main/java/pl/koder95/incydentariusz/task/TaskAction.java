package pl.koder95.incydentariusz.task;

import pl.koder95.incydentariusz.incident.IncidentStatus;

/**
 * Akcja wyzwalana odhaczeniem kroku albo ukończeniem checklisty (R-TASK-3). Każda wymaga uprawnień
 * analityka.
 */
public enum TaskAction {
  PUBLISH(IncidentStatus.PUBLISHED),
  INVESTIGATE(IncidentStatus.INVESTIGATING),
  MITIGATE(IncidentStatus.MITIGATED),
  RESOLVE(IncidentStatus.RESOLVED),
  REJECT(IncidentStatus.REJECTED),
  PUBLISH_REPORT(null);

  private final IncidentStatus target;

  TaskAction(IncidentStatus target) {
    this.target = target;
  }

  /** Status docelowy albo {@code null}, gdy akcja publikuje raport naprawczy. */
  public IncidentStatus target() {
    return target;
  }

  /** Skutek pokazywany przed odhaczeniem, np. „zmieni status na: Złagodzony”. */
  public String effect() {
    return target == null ? "opublikuje raport naprawczy" : "zmieni status na: " + target.label();
  }

  /**
   * Czy skutek już nastąpił, więc akcja nic nie zmieni. Dzięki temu nigdy nie cofa incydentu ani
   * nie otwiera zakończonego.
   */
  boolean isReached(IncidentStatus current, boolean reportPublished) {
    if (target == null) {
      return reportPublished;
    }
    return current.isClosed()
        || target != IncidentStatus.REJECTED && current.compareTo(target) >= 0;
  }
}
