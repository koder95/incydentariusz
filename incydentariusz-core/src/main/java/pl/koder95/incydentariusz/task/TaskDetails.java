package pl.koder95.incydentariusz.task;

import java.util.List;
import java.util.Set;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.organization.MemberRole;

/**
 * Treść zadania z formularza zarządcy.
 *
 * @param name nazwa
 * @param requiredRole najniższa rola przypisanych osób
 * @param action akcja po ukończeniu całej checklisty; {@code null} oznacza brak
 * @param steps kroki w kolejności; puste są pomijane
 * @param assignees identyfikatory kont przypisanych osób
 */
public record TaskDetails(
    String name,
    MemberRole requiredRole,
    TaskAction action,
    List<Step> steps,
    Set<Long> assignees) {

  static final int MAX_NAME = 200;
  static final int MAX_STEP = 500;
  static final int MAX_STEPS = 50;

  /**
   * Krok checklisty.
   *
   * @param id identyfikator zmienianego kroku; {@code null} dla nowego
   * @param text treść
   * @param action akcja po odhaczeniu; {@code null} oznacza brak
   */
  public record Step(Long id, String text, TaskAction action) {
    public Step {
      text = text == null ? "" : text.strip();
    }
  }

  /**
   * Sprawdza zasady R-TASK-1.
   *
   * @throws RuleViolationException gdy brakuje nazwy, roli albo kroków lub rola jest za niska dla
   *     akcji
   */
  public TaskDetails {
    name = name == null ? "" : name.strip();
    steps = steps.stream().filter(s -> !s.text().isEmpty()).toList();
    assignees = Set.copyOf(assignees);
    if (name.isEmpty() || name.length() > MAX_NAME) {
      throw new RuleViolationException("Podaj nazwę zadania, najwyżej " + MAX_NAME + " znaków.");
    }
    if (requiredRole == null) {
      throw new RuleViolationException("Wybierz wymaganą rolę.");
    }
    if (steps.isEmpty() || steps.size() > MAX_STEPS) {
      throw new RuleViolationException("Zadanie musi mieć od 1 do " + MAX_STEPS + " kroków.");
    }
    if (steps.stream().anyMatch(s -> s.text().length() > MAX_STEP)) {
      throw new RuleViolationException("Krok może mieć najwyżej " + MAX_STEP + " znaków.");
    }
    if ((action != null || steps.stream().anyMatch(s -> s.action() != null))
        && !requiredRole.includes(MemberRole.ANALYST)) {
      throw new RuleViolationException(
          "Akcje zadania zmieniają status albo publikują raport, więc wymagają co najmniej roli"
              + " „Analityk”.");
    }
  }
}
