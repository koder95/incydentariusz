package pl.koder95.incydentariusz.task;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Krok checklisty zadania. */
@Entity
@Table(name = "team_task_step")
public class TeamTaskStep {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "task_id", nullable = false, updatable = false)
  private TeamTask task;

  @Column(nullable = false)
  private int position;

  @Column(nullable = false, length = 500)
  private String text;

  @Enumerated(EnumType.STRING)
  @Column(length = 16)
  private TaskAction action;

  @Column(nullable = false)
  private boolean removed;

  protected TeamTaskStep() {}

  TeamTaskStep(TeamTask task) {
    this.task = task;
  }

  void describe(int position, String text, TaskAction action) {
    this.position = position;
    this.text = text;
    this.action = action;
  }

  /** Usuwa krok z zadania; odhaczony zostaje widoczny w incydencie. */
  void remove() {
    removed = true;
  }

  public Long getId() {
    return id;
  }

  int getPosition() {
    return position;
  }

  public String getText() {
    return text;
  }

  /** Akcja po odhaczeniu albo {@code null}. */
  public TaskAction getAction() {
    return action;
  }

  boolean isRemoved() {
    return removed;
  }
}
