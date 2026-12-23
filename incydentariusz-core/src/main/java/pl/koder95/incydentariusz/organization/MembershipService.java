package pl.koder95.incydentariusz.organization;

import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;

/**
 * Członkowie organizacji i ich role. Sprawdzenie, czy wywołujący może zarządzać członkami, należy
 * do {@link pl.koder95.incydentariusz.access.AccessPolicy}.
 */
@Service
@Transactional
public class MembershipService {

  private final MembershipRepository memberships;
  private final OrganizationService organizations;
  private final AppUserRepository users;
  private final Clock clock;
  private final ApplicationEventPublisher events;

  MembershipService(
      MembershipRepository memberships,
      OrganizationService organizations,
      AppUserRepository users,
      Clock clock,
      ApplicationEventPublisher events) {
    this.events = events;
    this.memberships = memberships;
    this.organizations = organizations;
    this.users = users;
    this.clock = clock;
  }

  /**
   * Dodaje do organizacji istniejące konto albo zmienia rolę obecnego członka.
   *
   * @param organizationSlug slug organizacji
   * @param email adres konta
   * @param role rola w organizacji
   * @return członkostwo
   * @throws RuleViolationException gdy nie ma potwierdzonego konta z tym adresem albo zmiana
   *     odebrałaby organizacji ostatniego zarządcę
   */
  public Membership add(String organizationSlug, String email, MemberRole role) {
    Organization organization = organizations.get(organizationSlug);
    AppUser user =
        users
            .findByEmail(email == null ? "" : email.strip().toLowerCase(Locale.ROOT))
            .filter(AppUser::isEmailVerified)
            .orElseThrow(() ->
                new RuleViolationException(
                    "Nie ma potwierdzonego konta z adresem %s. Poproś o założenie konta."
                        .formatted(email)));
    Optional<Membership> existing =
        memberships.findByOrganizationIdAndUserId(organization.getId(), user.getId());
    if (existing.isPresent()) {
      return changeRole(existing.get(), role);
    }
    return memberships.save(new Membership(organization, user, role, clock.instant()));
  }

  /** Zmienia rolę członka. */
  public Membership changeRole(String organizationSlug, long userId, MemberRole role) {
    return changeRole(find(organizationSlug, userId), role);
  }

  /** Usuwa członka z organizacji (konto zostaje). */
  public void remove(String organizationSlug, long userId) {
    Membership membership = find(organizationSlug, userId);
    requireAnotherManager(membership);
    memberships.delete(membership);
    publish(membership, null);
  }

  /** Członkowie organizacji z kontami, alfabetycznie. */
  @Transactional(readOnly = true)
  public List<Membership> members(String organizationSlug) {
    return memberships.findByOrganizationIdOrderByUserDisplayNameAsc(
        organizations.get(organizationSlug).getId());
  }

  /** Rola konta w organizacji, jeśli do niej należy. */
  @Transactional(readOnly = true)
  public Optional<MemberRole> roleOf(AppUser user, Organization organization) {
    if (user == null || user.getId() == null) {
      return Optional.empty();
    }
    return memberships
        .findByOrganizationIdAndUserId(organization.getId(), user.getId())
        .map(Membership::getRole);
  }

  /** Role konta we wszystkich jego organizacjach, według identyfikatora organizacji. */
  @Transactional(readOnly = true)
  public Map<Long, MemberRole> rolesOf(AppUser user) {
    if (user == null || user.getId() == null) {
      return Map.of();
    }
    return memberships.findByUserId(user.getId()).stream()
        .collect(Collectors.toMap(m -> m.getOrganization().getId(), Membership::getRole));
  }

  private Membership changeRole(Membership membership, MemberRole role) {
    if (role != MemberRole.MANAGER) {
      requireAnotherManager(membership);
    }
    membership.changeRole(role);
    publish(membership, role);
    return membership;
  }

  private void publish(Membership membership, MemberRole role) {
    events.publishEvent(
        new MembershipChanged(
            membership.getOrganization().getId(), membership.getUser().getId(), role));
  }

  private void requireAnotherManager(Membership membership) {
    if (membership.getRole() == MemberRole.MANAGER
        && memberships.countByOrganizationIdAndRole(
                membership.getOrganization().getId(), MemberRole.MANAGER)
            == 1) {
      throw new RuleViolationException(
          "Organizacja musi mieć co najmniej jednego zarządcę. Najpierw wyznacz innego.");
    }
  }

  private Membership find(String organizationSlug, long userId) {
    Organization organization = organizations.get(organizationSlug);
    return memberships
        .findByOrganizationIdAndUserId(organization.getId(), userId)
        .orElseThrow(() -> new ResourceNotFoundException("Nie ma takiego członka organizacji."));
  }
}
