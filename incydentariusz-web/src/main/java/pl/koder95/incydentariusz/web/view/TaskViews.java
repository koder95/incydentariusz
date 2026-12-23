package pl.koder95.incydentariusz.web.view;

import java.util.List;
import org.springframework.stereotype.Component;
import pl.koder95.incydentariusz.task.Checklist;
import pl.koder95.incydentariusz.task.TaskAction;
import pl.koder95.incydentariusz.web.view.Views.ChecklistStep;
import pl.koder95.incydentariusz.web.view.Views.ChecklistView;

/** Checklisty zadań w postaci do szablonów. */
@Component
public class TaskViews {

  private final ViewMapper views;

  TaskViews(ViewMapper views) {
    this.views = views;
  }

  /** Pełna checklista na stronie incydentu. */
  public ChecklistView full(Checklist checklist, String incidentId) {
    return view(checklist, incidentId, checklist.done() + " z " + checklist.items().size());
  }

  /** Same nieodhaczone kroki, do „Moich zadań”. */
  public ChecklistView todo(Checklist checklist, String incidentId) {
    return view(checklist, incidentId, null);
  }

  /** Skutek akcji albo {@code null}. */
  public static String effect(TaskAction action) {
    return action == null ? null : action.effect();
  }

  private ChecklistView view(Checklist checklist, String incidentId, String progress) {
    List<ChecklistStep> steps = checklist.items().stream().map(i -> step(i, incidentId)).toList();
    return new ChecklistView(
        checklist.name(),
        checklist.assignees().isEmpty() ? null : String.join(", ", checklist.assignees()),
        effect(checklist.effect()),
        progress,
        checklist.canCheck(),
        steps);
  }

  private ChecklistStep step(Checklist.Item item, String incidentId) {
    String info = null;
    if (item.checked()) {
      String at = views.display(item.checkedAt());
      info = item.checkedBy() == null ? at : item.checkedBy() + ", " + at;
    }
    return new ChecklistStep(
        "/incidents/" + incidentId + "/tasks/" + item.stepId(),
        item.text(),
        effect(item.effect()),
        item.version(),
        item.checked(),
        info);
  }
}
