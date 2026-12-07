package pl.koder95.incydentariusz.incident;

import static org.assertj.core.api.Assertions.assertThat;
import static pl.koder95.incydentariusz.incident.IncidentStatus.DRAFT;
import static pl.koder95.incydentariusz.incident.IncidentStatus.INVESTIGATING;
import static pl.koder95.incydentariusz.incident.IncidentStatus.MITIGATED;
import static pl.koder95.incydentariusz.incident.IncidentStatus.PUBLISHED;
import static pl.koder95.incydentariusz.incident.IncidentStatus.REJECTED;
import static pl.koder95.incydentariusz.incident.IncidentStatus.RESOLVED;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class IncidentStatusTest {

  @Test
  void draftCanOnlyBePublished() {
    assertThat(DRAFT.allowedTransitions()).containsExactly(PUBLISHED);
    assertThat(DRAFT.canTransitionTo(REJECTED)).isFalse();
  }

  @Test
  void resolvedAndRejectedCanBeReopened() {
    assertThat(RESOLVED.allowedTransitions()).containsExactly(INVESTIGATING);
    assertThat(REJECTED.allowedTransitions()).containsExactly(INVESTIGATING);
  }

  @Test
  void mitigatedCannotBeRejected() {
    assertThat(MITIGATED.canTransitionTo(REJECTED)).isFalse();
    assertThat(MITIGATED.canTransitionTo(RESOLVED)).isTrue();
  }

  @ParameterizedTest
  @EnumSource(IncidentStatus.class)
  void nothingTransitionsToItselfOrBackToDraft(IncidentStatus status) {
    assertThat(status.allowedTransitions()).doesNotContain(status, DRAFT);
  }

  @Test
  void onlyDraftIsHidden() {
    assertThat(DRAFT.isPublic()).isFalse();
    assertThat(PUBLISHED.isPublic()).isTrue();
  }
}
