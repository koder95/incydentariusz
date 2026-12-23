package pl.koder95.incydentariusz.task;

import java.time.Instant;
import java.util.List;

/**
 * Checklista jednego zadania w incydencie.
 *
 * @param taskId zadanie
 * @param name nazwa zadania
 * @param assignees przypisane osoby; pusta w zakończonym incydencie
 * @param effect akcja, którą wyzwoli ukończenie checklisty; {@code null}, gdy nic się nie stanie
 * @param canCheck czy oglądający może odhaczać
 * @param items kroki w kolejności
 */
public record Checklist(
    long taskId,
    String name,
    List<String> assignees,
    TaskAction effect,
    boolean canCheck,
    List<Item> items) {

  /**
   * Krok checklisty w incydencie.
   *
   * @param text treść; dla odhaczonego ta z chwili odhaczenia
   * @param effect akcja, którą wyzwoli odhaczenie; {@code null}, gdy nic się nie stanie
   * @param version akcje kroku i zadania widziane przez oglądającego; do {@link
   *     ChecklistService#check}
   * @param checkedBy kto odhaczył; {@code null} dla nieodhaczonego i gdy konto usunięto
   * @param checkedAt kiedy odhaczono; {@code null} oznacza nieodhaczony
   */
  public record Item(
      long stepId,
      String text,
      TaskAction effect,
      String version,
      String checkedBy,
      Instant checkedAt) {

    public boolean checked() {
      return checkedAt != null;
    }
  }

  /** Liczba odhaczonych kroków. */
  public long done() {
    return items.stream().filter(Item::checked).count();
  }
}
