package pl.koder95.incydentariusz.organization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.user.AppUser;

class SlugPolicyTest {

  private final ReservedSlugRepository repository = mock(ReservedSlugRepository.class);
  private SlugPolicy policy;
  private AppUser serviceOwner;
  private AppUser alice;
  private AppUser bob;

  @BeforeEach
  void setUp() {
    policy =
        new SlugPolicy(
            repository,
            new IncydentariuszProperties(
                null, null, List.of("ACME", " kdr "), null, false, null, null, null));
    serviceOwner = user(1L, true);
    alice = user(2L, false);
    bob = user(3L, false);
    when(repository.findById(org.mockito.ArgumentMatchers.anyString()))
        .thenReturn(Optional.empty());
  }

  @Test
  void configuredSlugsBelongToServiceOwner() {
    assertThat(policy.isReserved("acme")).isTrue();
    assertThatThrownBy(() -> policy.checkCanUse("acme", alice))
        .isInstanceOf(RuleViolationException.class)
        .hasMessageContaining("ACME");
    assertThatThrownBy(() -> policy.checkCanUse("kdr", null))
        .isInstanceOf(RuleViolationException.class);
    assertThatCode(() -> policy.checkCanUse("kdr", serviceOwner)).doesNotThrowAnyException();
  }

  @Test
  void databaseReservationBelongsToItsOwner() {
    when(repository.findById("zeta"))
        .thenReturn(Optional.of(new ReservedSlug("zeta", alice, null, Instant.EPOCH)));
    assertThatCode(() -> policy.checkCanUse("zeta", alice)).doesNotThrowAnyException();
    assertThatThrownBy(() -> policy.checkCanUse("zeta", bob))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> policy.checkCanUse("zeta", serviceOwner))
        .isInstanceOf(RuleViolationException.class);
  }

  @Test
  void reservationWithoutOwnerBelongsToServiceOwner() {
    when(repository.findById("omega"))
        .thenReturn(Optional.of(new ReservedSlug("omega", null, null, Instant.EPOCH)));
    assertThatThrownBy(() -> policy.checkCanUse("omega", alice))
        .isInstanceOf(RuleViolationException.class);
    assertThatCode(() -> policy.checkCanUse("omega", serviceOwner)).doesNotThrowAnyException();
  }

  @Test
  void freeSlugCanBeUsedByAnyone() {
    assertThat(policy.isReserved("or1")).isFalse();
    assertThatCode(() -> policy.checkCanUse("or1", bob)).doesNotThrowAnyException();
  }

  private static AppUser user(long id, boolean serviceOwner) {
    AppUser user = mock(AppUser.class);
    when(user.getId()).thenReturn(id);
    when(user.isServiceOwner()).thenReturn(serviceOwner);
    return user;
  }
}
