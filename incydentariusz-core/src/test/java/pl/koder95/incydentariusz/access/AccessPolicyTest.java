package pl.koder95.incydentariusz.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.organization.MemberRole;
import pl.koder95.incydentariusz.organization.MembershipService;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.Role;

class AccessPolicyTest {

  private final MembershipService memberships = mock(MembershipService.class);
  private final AccessPolicy policy = new AccessPolicy(memberships);
  private final Organization acme = mock(Organization.class);
  private final AppUser admin = user(1, Role.ADMIN);
  private final AppUser reporter = user(2, Role.READER);
  private final AppUser analyst = user(3, Role.READER);
  private final AppUser manager = user(4, Role.READER);
  private final AppUser outsider = user(5, Role.READER);

  @BeforeEach
  void setUp() {
    when(memberships.roleOf(reporter, acme)).thenReturn(Optional.of(MemberRole.REPORTER));
    when(memberships.roleOf(analyst, acme)).thenReturn(Optional.of(MemberRole.ANALYST));
    when(memberships.roleOf(manager, acme)).thenReturn(Optional.of(MemberRole.MANAGER));
    when(memberships.roleOf(outsider, acme)).thenReturn(Optional.empty());
  }

  @Test
  void rolesBuildOnEachOther() {
    assertThat(policy.canReport(reporter, acme)).isTrue();
    assertThat(policy.canManage(analyst, acme)).isFalse();
    assertThat(policy.canManage(manager, acme)).isTrue();
    assertThat(policy.canDecideAffected(analyst, acme)).isFalse();
    assertThat(policy.canDecideAffected(manager, acme)).isTrue();
    assertThat(policy.canModerateAffected(manager)).isFalse();
    assertThat(policy.canModerateAffected(admin)).isTrue();
    assertThat(policy.canModerateContent(manager)).isFalse();
    assertThat(policy.canModerateContent(null)).isFalse();
    assertThat(policy.canModerateContent(admin)).isTrue();
    assertThat(policy.canChangeStatus(manager, incident(IncidentStatus.PUBLISHED, null))).isTrue();
    assertThat(policy.canReport(outsider, acme)).isFalse();
    assertThat(policy.canReport(null, acme)).isFalse();
  }

  @Test
  void onlyAdministratorEditsCategories() {
    assertThat(policy.canEditCategories(admin)).isTrue();
    assertThat(policy.canEditCategories(manager)).isFalse();
    assertThat(policy.canEditCategories(null)).isFalse();
  }

  @Test
  void teamSeesRequestsAndAuthorOrAnalystChangesThem() {
    assertThat(policy.canSeeRequests(reporter, acme)).isTrue();
    assertThat(policy.canSeeRequests(outsider, acme)).isFalse();
    assertThat(policy.canSeeRequests(null, acme)).isFalse();
    assertThat(policy.canChangeRequest(reporter, acme, 2)).isTrue();
    assertThat(policy.canChangeRequest(reporter, acme, 3)).isFalse();
    assertThat(policy.canChangeRequest(analyst, acme, 2)).isTrue();
    // Autor spoza zespołu już nie zmienia zgłoszenia.
    assertThat(policy.canChangeRequest(outsider, acme, 5)).isFalse();
    assertThat(policy.canChangeRequest(null, acme, 2)).isFalse();
  }

  @Test
  void onlyAnalystsManageVulnerabilities() {
    Incident published = incident(IncidentStatus.PUBLISHED, reporter);
    assertThat(policy.canManageVulnerabilities(analyst, published)).isTrue();
    assertThat(policy.canManageVulnerabilities(manager, published)).isTrue();
    assertThat(policy.canManageVulnerabilities(admin, published)).isTrue();
    assertThat(policy.canManageVulnerabilities(reporter, published)).isFalse();
    assertThat(policy.canManageVulnerabilities(outsider, published)).isFalse();
    assertThat(policy.canManageVulnerabilities(null, published)).isFalse();
  }

  @Test
  void dependenciesAreRestrictedToAnalysts() {
    assertThat(policy.canManageDependencies(analyst, acme)).isTrue();
    assertThat(policy.canManageDependencies(manager, acme)).isTrue();
    assertThat(policy.canManageDependencies(admin, acme)).isTrue();
    assertThat(policy.canManageDependencies(reporter, acme)).isFalse();
    assertThat(policy.canManageDependencies(outsider, acme)).isFalse();
    assertThat(policy.canManageDependencies(null, acme)).isFalse();
  }

  @Test
  void administratorMayDoEverything() {
    Incident draft = incident(IncidentStatus.DRAFT, reporter);
    assertThat(policy.canManage(admin, acme)).isTrue();
    assertThat(policy.canView(admin, draft)).isTrue();
    assertThat(policy.canChangeStatus(admin, draft)).isTrue();
  }

  @Test
  void draftsStayInsideOrganization() {
    Incident draft = incident(IncidentStatus.DRAFT, reporter);
    assertThat(policy.canView(reporter, draft)).isTrue();
    assertThat(policy.canView(outsider, draft)).isFalse();
    assertThat(policy.canView(null, draft)).isFalse();
    assertThat(policy.canView(null, incident(IncidentStatus.PUBLISHED, reporter))).isTrue();
  }

  @Test
  void reporterEditsOnlyOwnDraftsAndNeverPublishes() {
    Incident own = incident(IncidentStatus.DRAFT, reporter);
    assertThat(policy.canEdit(reporter, own)).isTrue();
    assertThat(policy.canDeleteDraft(reporter, own)).isTrue();
    assertThat(policy.canChangeStatus(reporter, own)).isFalse();
    assertThat(policy.canEdit(reporter, incident(IncidentStatus.DRAFT, analyst))).isFalse();
    assertThat(policy.canEdit(reporter, incident(IncidentStatus.PUBLISHED, reporter))).isFalse();
  }

  @Test
  void hiddenDetailsAreForMembersOnly() {
    Incident hidden = incident(IncidentStatus.PUBLISHED, analyst);
    when(hidden.isDetailsHidden()).thenReturn(true);
    assertThat(policy.canView(null, hidden)).isTrue();
    assertThat(policy.canSeeDetails(null, hidden)).isFalse();
    assertThat(policy.canSeeDetails(outsider, hidden)).isFalse();
    assertThat(policy.canSeeDetails(reporter, hidden)).isTrue();
    assertThat(policy.canSeeDetails(admin, hidden)).isTrue();
    assertThat(policy.canSeeDetails(null, incident(IncidentStatus.PUBLISHED, analyst))).isTrue();
  }

  @Test
  void disabledAccountLosesRights() {
    AppUser blocked = user(6, Role.ADMIN);
    when(blocked.isEnabled()).thenReturn(false);
    assertThat(policy.canManage(blocked, acme)).isFalse();
  }

  private Incident incident(IncidentStatus status, AppUser author) {
    Incident incident = mock(Incident.class);
    when(incident.getStatus()).thenReturn(status);
    when(incident.getOwnerOrganization()).thenReturn(acme);
    when(incident.getAuthor()).thenReturn(author);
    return incident;
  }

  private static AppUser user(long id, Role role) {
    AppUser user = mock(AppUser.class);
    when(user.getId()).thenReturn(id);
    when(user.getRole()).thenReturn(role);
    when(user.isEnabled()).thenReturn(true);
    return user;
  }

  @Test
  void organizationsAreCreatedByConfirmedAccountsAndVerifiedByAdministrator() {
    AppUser confirmed = user(7, Role.READER);
    when(confirmed.isEmailVerified()).thenReturn(true);
    assertThat(policy.canCreateOrganization(confirmed)).isTrue();
    assertThat(policy.canCreateOrganization(admin)).isTrue();
    assertThat(policy.canCreateOrganization(outsider)).as("niepotwierdzony adres").isFalse();
    assertThat(policy.canCreateOrganization(null)).isFalse();
    when(confirmed.isEnabled()).thenReturn(false);
    assertThat(policy.canCreateOrganization(confirmed)).isFalse();

    assertThat(policy.canVerifyOrganization(admin)).isTrue();
    assertThat(policy.canVerifyOrganization(outsider)).isFalse();
    assertThat(policy.canManageInformants(admin)).isTrue();
    assertThat(policy.canManageInformants(outsider)).isFalse();
  }
}
