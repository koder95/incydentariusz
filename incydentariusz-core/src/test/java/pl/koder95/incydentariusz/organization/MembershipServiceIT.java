package pl.koder95.incydentariusz.organization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static pl.koder95.incydentariusz.TestData.uniqueSlug;

import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.testcontainers.junit.jupiter.Testcontainers;
import pl.koder95.incydentariusz.PostgresTestcontainersConfiguration;
import pl.koder95.incydentariusz.TestData;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;
import pl.koder95.incydentariusz.user.Role;

@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class MembershipServiceIT {

  @Autowired OrganizationService organizations;
  @Autowired MembershipService memberships;
  @Autowired AppUserRepository users;

  String org;
  AppUser founder;
  AppUser colleague;

  @BeforeEach
  void setUp() {
    founder = verified(TestData.user(users, Role.READER));
    colleague = verified(TestData.user(users, Role.READER));
    org = organizations.create(uniqueSlug(), "Zespołowa", founder).getSlug();
  }

  @Test
  void founderBecomesManager() {
    assertThat(memberships.roleOf(founder, organizations.get(org))).contains(MemberRole.MANAGER);
  }

  @Test
  void membersAreAddedByEmailAndRoleCanChange() {
    memberships.add(org, " " + colleague.getEmail().toUpperCase() + " ", MemberRole.REPORTER);
    memberships.add(org, colleague.getEmail(), MemberRole.ANALYST);
    assertThat(memberships.members(org))
        .extracting(m -> m.getUser().getEmail(), Membership::getRole)
        .contains(tuple(colleague.getEmail(), MemberRole.ANALYST));
    assertThat(memberships.rolesOf(colleague)).containsValue(MemberRole.ANALYST);
  }

  @Test
  void unknownOrUnconfirmedAccountsCannotJoin() {
    AppUser unconfirmed = TestData.user(users, Role.READER);
    assertThatThrownBy(() -> memberships.add(org, "nikt@example.test", MemberRole.REPORTER))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> memberships.add(org, unconfirmed.getEmail(), MemberRole.REPORTER))
        .isInstanceOf(RuleViolationException.class);
  }

  @Test
  void organizationKeepsAtLeastOneManager() {
    assertThatThrownBy(() -> memberships.remove(org, founder.getId()))
        .isInstanceOf(RuleViolationException.class)
        .hasMessageContaining("zarządcę");
    assertThatThrownBy(() -> memberships.changeRole(org, founder.getId(), MemberRole.ANALYST))
        .isInstanceOf(RuleViolationException.class);

    memberships.add(org, colleague.getEmail(), MemberRole.MANAGER);
    memberships.remove(org, founder.getId());
    assertThat(memberships.roleOf(founder, organizations.get(org))).isEmpty();
  }

  private AppUser verified(AppUser user) {
    user.verifyEmail(Instant.now());
    return users.save(user);
  }
}
