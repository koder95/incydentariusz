package pl.koder95.incydentariusz.subscription;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentRepository;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.organization.IncidentGroup;
import pl.koder95.incydentariusz.organization.IncidentGroupRepository;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.organization.OrganizationRepository;
import pl.koder95.incydentariusz.project.Project;
import pl.koder95.incydentariusz.project.ProjectRepository;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;

/**
 * Subskrypcje kont. Kto może zobaczyć cel (np. czy incydent nie jest cudzym szkicem), sprawdza
 * warstwa web przed wywołaniem {@link #follow}.
 */
@Service
@Transactional
public class SubscriptionService {

  private static final SecureRandom RANDOM = new SecureRandom();

  private final SubscriptionRepository subscriptions;
  private final AppUserRepository users;
  private final OrganizationRepository organizations;
  private final ProjectRepository projects;
  private final IncidentGroupRepository groups;
  private final IncidentRepository incidents;
  private final Clock clock;

  SubscriptionService(
      SubscriptionRepository subscriptions,
      AppUserRepository users,
      OrganizationRepository organizations,
      ProjectRepository projects,
      IncidentGroupRepository groups,
      IncidentRepository incidents,
      Clock clock) {
    this.subscriptions = subscriptions;
    this.users = users;
    this.organizations = organizations;
    this.projects = projects;
    this.groups = groups;
    this.incidents = incidents;
    this.clock = clock;
  }

  /**
   * Subskrybuje cel; ponowne wywołanie zwraca istniejącą subskrypcję bez zmian. Nowa subskrypcja
   * dostaje domyślny kanał konta i nie ma progu ważności.
   *
   * @param user konto
   * @param type rodzaj celu
   * @param targetId identyfikator wewnętrzny celu
   * @return subskrypcja
   */
  public Subscription follow(AppUser user, SubscriptionTarget type, long targetId) {
    return subscriptions
        .findByUserIdAndTargetTypeAndTargetId(user.getId(), type, targetId)
        .orElseGet(() ->
            subscriptions.save(
                new Subscription(
                    user,
                    type,
                    targetId,
                    user.getNotificationChannel(),
                    newToken(),
                    clock.instant())));
  }

  /** Kończy subskrypcję celu, jeśli istnieje. */
  public void unfollow(AppUser user, SubscriptionTarget type, long targetId) {
    subscriptions
        .findByUserIdAndTargetTypeAndTargetId(user.getId(), type, targetId)
        .ifPresent(subscriptions::delete);
  }

  /** Czy konto subskrybuje cel. */
  @Transactional(readOnly = true)
  public boolean isFollowing(AppUser user, SubscriptionTarget type, long targetId) {
    return user != null
        && subscriptions
            .findByUserIdAndTargetTypeAndTargetId(user.getId(), type, targetId)
            .isPresent();
  }

  /**
   * Zmienia próg ważności i kanał subskrypcji konta.
   *
   * @throws ResourceNotFoundException gdy subskrypcja nie należy do konta
   */
  public Subscription configure(
      AppUser user, long subscriptionId, Severity minSeverity, NotificationChannel channel) {
    Subscription subscription = own(user, subscriptionId);
    subscription.configure(minSeverity, channel);
    return subscription;
  }

  /**
   * Usuwa subskrypcję konta.
   *
   * @throws ResourceNotFoundException gdy subskrypcja nie należy do konta
   */
  public void remove(AppUser user, long subscriptionId) {
    subscriptions.delete(own(user, subscriptionId));
  }

  /** Zmienia domyślny kanał nowych subskrypcji konta. */
  public void changeDefaultChannel(AppUser user, NotificationChannel channel) {
    users.findById(user.getId()).orElseThrow().changeNotificationChannel(channel);
  }

  /**
   * Wypisuje z subskrypcji linkiem z e-maila (bez logowania).
   *
   * @param token token z linku
   * @return opis celu, z którego wypisano, albo pusty wynik dla nieznanego tokenu
   */
  public Optional<FollowedTarget> unsubscribe(String token) {
    if (token == null || token.isBlank()) {
      return Optional.empty();
    }
    return subscriptions
        .findByUnsubscribeToken(token.strip())
        .map(s -> {
          FollowedTarget described = describe(List.of(s)).getFirst();
          subscriptions.delete(s);
          return described;
        });
  }

  /** Subskrypcja o podanym tokenie wypisu, bez zmian. */
  @Transactional(readOnly = true)
  public Optional<FollowedTarget> findByToken(String token) {
    if (token == null || token.isBlank()) {
      return Optional.empty();
    }
    return subscriptions
        .findByUnsubscribeToken(token.strip())
        .map(s -> describe(List.of(s)).getFirst());
  }

  /** Subskrypcje konta z opisami celów, od najnowszych. */
  @Transactional(readOnly = true)
  public List<FollowedTarget> list(AppUser user) {
    return describe(subscriptions.findByUserIdOrderByCreatedAtDesc(user.getId()));
  }

  /** Opisuje cele subskrypcji (nazwa i ścieżka strony). */
  @Transactional(readOnly = true)
  public List<FollowedTarget> describe(List<Subscription> list) {
    Map<SubscriptionTarget, List<Long>> ids = new EnumMap<>(SubscriptionTarget.class);
    for (Subscription s : list) {
      ids.computeIfAbsent(s.getTargetType(), t -> new ArrayList<>()).add(s.getTargetId());
    }
    Map<Long, Organization> orgs =
        byId(
            organizations.findAllById(get(ids, SubscriptionTarget.ORGANIZATION)),
            Organization::getId);
    Map<Long, Project> projectsById =
        byId(projects.findAllById(get(ids, SubscriptionTarget.PROJECT)), Project::getId);
    Map<Long, IncidentGroup> groupsById =
        byId(groups.findAllById(get(ids, SubscriptionTarget.INCIDENT_GROUP)), IncidentGroup::getId);
    Map<Long, Incident> incidentsById =
        byId(incidents.findAllById(get(ids, SubscriptionTarget.INCIDENT)), Incident::getId);
    List<FollowedTarget> described = new ArrayList<>(list.size());
    for (Subscription s : list) {
      long id = s.getTargetId();
      FollowedTarget target =
          switch (s.getTargetType()) {
            case ORGANIZATION -> {
              Organization o = orgs.get(id);
              yield o == null
                  ? missing(s)
                  : new FollowedTarget(s, o.getName(), "/orgs/" + o.getSlug());
            }
            case PROJECT -> {
              Project p = projectsById.get(id);
              yield p == null
                  ? missing(s)
                  : new FollowedTarget(
                      s,
                      p.getName() + " · " + p.getOrganization().getName(),
                      "/projects/" + p.getOrganization().getSlug() + "/" + p.getSlug());
            }
            case INCIDENT_GROUP -> {
              IncidentGroup g = groupsById.get(id);
              yield g == null
                  ? missing(s)
                  : new FollowedTarget(
                      s,
                      g.getName() + " · " + g.getOrganization().getName(),
                      "/orgs/" + g.getOrganization().getSlug() + "/groups/" + g.getSlug());
            }
            case INCIDENT -> {
              Incident i = incidentsById.get(id);
              yield i == null
                  ? missing(s)
                  : new FollowedTarget(
                      s,
                      // Tytułu zablokowanego incydentu nie widzi już osoba spoza zespołu.
                      i.isBlocked() ? i.getPublicId() : i.getPublicId() + " · " + i.getTitle(),
                      "/incidents/" + i.getPublicId());
            }
          };
      described.add(target);
    }
    return described;
  }

  private Subscription own(AppUser user, long subscriptionId) {
    return subscriptions
        .findById(subscriptionId)
        .filter(s -> s.getUser().getId().equals(user.getId()))
        .orElseThrow(() -> new ResourceNotFoundException("Nie ma takiej subskrypcji."));
  }

  private static FollowedTarget missing(Subscription s) {
    return new FollowedTarget(s, s.getTargetType().label() + " (usunięty)", null);
  }

  private static List<Long> get(Map<SubscriptionTarget, List<Long>> ids, SubscriptionTarget type) {
    return ids.getOrDefault(type, List.of());
  }

  private static <T> Map<Long, T> byId(List<T> items, Function<T, Long> id) {
    return items.stream().collect(Collectors.toMap(id, Function.identity()));
  }

  static String newToken() {
    byte[] bytes = new byte[32];
    RANDOM.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }
}
