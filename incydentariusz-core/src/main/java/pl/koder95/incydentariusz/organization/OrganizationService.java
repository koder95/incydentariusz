package pl.koder95.incydentariusz.organization;

import java.time.Clock;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.common.Slugs;
import pl.koder95.incydentariusz.common.WebAddresses;
import pl.koder95.incydentariusz.incident.IncidentRepository;
import pl.koder95.incydentariusz.project.Project;
import pl.koder95.incydentariusz.project.ProjectRepository;
import pl.koder95.incydentariusz.user.AppUser;

/**
 * Organizacje, ich grupy incydentów i projekty.
 *
 * <p>Slugi organizacji i grup wchodzą do identyfikatorów incydentów, więc po utworzeniu pierwszego
 * incydentu nie można ich zmienić. Grupę można wtedy tylko zarchiwizować.
 */
@Service
@Transactional
public class OrganizationService {

  private static final int NAME_LENGTH = 200;
  private static final int GROUP_NAME_LENGTH = 100;
  private static final int DESCRIPTION_LENGTH = 2000;

  private final OrganizationRepository organizations;
  private final IncidentGroupRepository groups;
  private final ProjectRepository projects;
  private final IncidentRepository incidents;
  private final MembershipRepository memberships;
  private final SlugPolicy slugPolicy;
  private final Clock clock;

  OrganizationService(
      OrganizationRepository organizations,
      IncidentGroupRepository groups,
      ProjectRepository projects,
      IncidentRepository incidents,
      MembershipRepository memberships,
      SlugPolicy slugPolicy,
      Clock clock) {
    this.memberships = memberships;
    this.organizations = organizations;
    this.groups = groups;
    this.projects = projects;
    this.incidents = incidents;
    this.slugPolicy = slugPolicy;
    this.clock = clock;
  }

  /**
   * Zakłada organizację; jej właścicielem i pierwszym zarządcą zostaje {@code actor}.
   *
   * @param slug slug organizacji (2–16 liter lub cyfr)
   * @param name nazwa wyświetlana
   * @param actor zakładający
   * @return nowa organizacja
   * @throws RuleViolationException gdy slug jest zajęty, zastrzeżony lub niepoprawny
   */
  public Organization create(String slug, String name, AppUser actor) {
    String normalized = Slugs.requireIdPart(slug);
    slugPolicy.checkCanUse(normalized, actor);
    if (organizations.existsBySlug(normalized)) {
      throw new RuleViolationException("Slug „%s” jest już zajęty.".formatted(slug));
    }
    Organization organization =
        organizations.save(
            new Organization(normalized, requireName(name, NAME_LENGTH), actor, clock.instant()));
    if (actor != null) {
      memberships.save(new Membership(organization, actor, MemberRole.MANAGER, clock.instant()));
    }
    return organization;
  }

  /**
   * Zakłada organizację od razu ze stroną i opisem.
   *
   * @see #create(String, String, AppUser)
   */
  public Organization create(
      String slug, String name, String website, String description, AppUser actor) {
    Organization organization = create(slug, name, actor);
    organization.describe(
        organization.getName(), WebAddresses.optional(website), optionalText(description));
    return organization;
  }

  /**
   * Zmienia opis organizacji.
   *
   * @param slug slug organizacji
   * @param name nazwa wyświetlana
   * @param website adres strony, opcjonalny
   * @param description opis, opcjonalny
   * @return zmieniona organizacja
   */
  public Organization describe(String slug, String name, String website, String description) {
    Organization organization = get(slug);
    organization.describe(
        requireName(name, NAME_LENGTH), WebAddresses.optional(website), optionalText(description));
    return organization;
  }

  /**
   * Oznacza organizację jako zweryfikowaną (potwierdzoną przez administratora) lub zdejmuje
   * oznaczenie.
   *
   * @param slug slug organizacji
   * @param verified czy organizacja jest zweryfikowana
   * @return zmieniona organizacja
   */
  public Organization markVerified(String slug, boolean verified) {
    Organization organization = get(slug);
    organization.markVerified(verified);
    return organization;
  }

  /**
   * Zmienia slug organizacji, dopóki nie ma ona incydentów.
   *
   * @param slug obecny slug
   * @param newSlug nowy slug
   * @param actor wykonujący zmianę
   * @return zmieniona organizacja
   * @throws RuleViolationException gdy organizacja ma incydenty albo nowy slug jest niedostępny
   */
  public Organization changeSlug(String slug, String newSlug, AppUser actor) {
    Organization organization = get(slug);
    if (incidents.existsByOwnerOrganization(organization)) {
      throw new RuleViolationException(
          "Organizacja ma już incydenty, więc jej slug jest częścią ich identyfikatorów.");
    }
    String normalized = Slugs.requireIdPart(newSlug);
    slugPolicy.checkCanUse(normalized, actor);
    if (organizations.existsBySlug(normalized)) {
      throw new RuleViolationException("Slug „%s” jest już zajęty.".formatted(newSlug));
    }
    organization.changeSlug(normalized);
    return organization;
  }

  /**
   * Zwraca organizację.
   *
   * @param slug slug organizacji, wielkość liter bez znaczenia
   * @return organizacja
   * @throws ResourceNotFoundException gdy organizacja nie istnieje
   */
  @Transactional(readOnly = true)
  public Organization get(String slug) {
    String normalized = Slugs.normalize(slug);
    return organizations
        .findBySlug(normalized == null ? "" : normalized)
        .orElseThrow(() -> new ResourceNotFoundException("Nie ma organizacji " + slug + "."));
  }

  /** Wszystkie organizacje w kolejności nazw. */
  @Transactional(readOnly = true)
  public List<Organization> list() {
    return organizations.findAllByOrderByNameAsc();
  }

  /**
   * Tworzy grupę incydentów w organizacji.
   *
   * @param organizationSlug slug organizacji
   * @param slug slug grupy (2–16 liter lub cyfr), unikalny w organizacji
   * @param name nazwa grupy
   * @param description opis, opcjonalny
   * @return nowa grupa
   * @throws RuleViolationException gdy slug jest zajęty, niepoprawny albo to zastrzeżony {@code
   *     inf}
   */
  public IncidentGroup createGroup(
      String organizationSlug, String slug, String name, String description) {
    rejectInformantSlug(Slugs.normalize(slug));
    return addGroup(organizationSlug, slug, name, description);
  }

  /**
   * Tworzy grupę {@code INF} na incydenty samej instancji informatora (R-ORG-4). Tylko dla
   * administracji.
   *
   * @throws RuleViolationException gdy organizacja ma już tę grupę
   */
  public IncidentGroup createInformantGroup(String organizationSlug) {
    return addGroup(
        organizationSlug,
        IncidentGroup.INFORMANT_GROUP_SLUG,
        "Informatorzy",
        "Incydenty instancji informatorów.");
  }

  private static void rejectInformantSlug(String slug) {
    if (IncidentGroup.INFORMANT_GROUP_SLUG.equals(slug)) {
      throw new RuleViolationException(
          "Slug INF jest zastrzeżony dla incydentów instancji informatora. Taką grupę tworzy"
              + " administrator.");
    }
  }

  private IncidentGroup addGroup(
      String organizationSlug, String slug, String name, String description) {
    Organization organization = get(organizationSlug);
    String normalized = Slugs.requireIdPart(slug);
    if (groups.existsByOrganizationAndSlug(organization, normalized)) {
      throw new RuleViolationException(
          "Organizacja %s ma już grupę %s."
              .formatted(organization.getCode(), normalized.toUpperCase()));
    }
    return groups.save(
        new IncidentGroup(
            organization,
            normalized,
            requireName(name, GROUP_NAME_LENGTH),
            optionalText(description),
            clock.instant()));
  }

  /**
   * Zmienia slug grupy, dopóki nie ma ona incydentów.
   *
   * @param organizationSlug slug organizacji
   * @param slug obecny slug grupy
   * @param newSlug nowy slug grupy
   * @return zmieniona grupa
   */
  public IncidentGroup changeGroupSlug(String organizationSlug, String slug, String newSlug) {
    IncidentGroup group = getGroup(organizationSlug, slug);
    if (incidents.existsByGroup(group)) {
      throw new RuleViolationException(
          "Grupa ma już incydenty, więc jej slug jest częścią ich identyfikatorów. "
              + "Można ją tylko zarchiwizować.");
    }
    String normalized = Slugs.requireIdPart(newSlug);
    rejectInformantSlug(group.getSlug());
    rejectInformantSlug(normalized);
    if (groups.existsByOrganizationAndSlug(group.getOrganization(), normalized)) {
      throw new RuleViolationException(
          "Organizacja ma już grupę %s.".formatted(normalized.toUpperCase()));
    }
    group.changeSlug(normalized);
    return group;
  }

  /**
   * Archiwizuje grupę: zostaje w identyfikatorach, ale nie przyjmuje nowych incydentów.
   *
   * @param organizationSlug slug organizacji
   * @param slug slug grupy
   * @return zarchiwizowana grupa
   */
  public IncidentGroup archiveGroup(String organizationSlug, String slug) {
    IncidentGroup group = getGroup(organizationSlug, slug);
    group.archive();
    return group;
  }

  /**
   * Zwraca grupę incydentów organizacji.
   *
   * @param organizationSlug slug organizacji
   * @param slug slug grupy
   * @return grupa wraz z organizacją
   * @throws ResourceNotFoundException gdy organizacja lub grupa nie istnieje
   */
  @Transactional(readOnly = true)
  public IncidentGroup getGroup(String organizationSlug, String slug) {
    Organization organization = get(organizationSlug);
    String normalized = Slugs.normalize(slug);
    return groups
        .findByOrganizationAndSlug(organization, normalized == null ? "" : normalized)
        .orElseThrow(() ->
            new ResourceNotFoundException(
                "Organizacja %s nie ma grupy %s.".formatted(organization.getCode(), slug)));
  }

  /** Grupy incydentów organizacji w kolejności slugów. */
  @Transactional(readOnly = true)
  public List<IncidentGroup> groups(String organizationSlug) {
    return groups.findByOrganizationOrderBySlugAsc(get(organizationSlug));
  }

  /**
   * Tworzy projekt organizacji.
   *
   * @param organizationSlug slug organizacji
   * @param slug slug projektu (litery, cyfry, myślniki), unikalny w organizacji
   * @param name nazwa projektu
   * @param repoUrl adres repozytorium, opcjonalny
   * @return nowy projekt
   */
  public Project createProject(String organizationSlug, String slug, String name, String repoUrl) {
    Organization organization = get(organizationSlug);
    String normalized = Slugs.requireHyphenated(slug);
    if (projects.existsByOrganizationAndSlug(organization, normalized)) {
      throw new RuleViolationException(
          "Organizacja %s ma już projekt %s.".formatted(organization.getCode(), normalized));
    }
    return projects.save(
        new Project(
            organization,
            normalized,
            requireName(name, NAME_LENGTH),
            WebAddresses.optional(repoUrl),
            clock.instant()));
  }

  /**
   * Zmienia nazwę i adres repozytorium projektu. Slug pozostaje bez zmian, bo jest w adresach.
   *
   * @param organizationSlug slug organizacji
   * @param slug slug projektu
   * @param name nazwa projektu
   * @param repoUrl adres repozytorium, opcjonalny
   * @return zmieniony projekt
   */
  public Project describeProject(
      String organizationSlug, String slug, String name, String repoUrl) {
    Project project = getProject(organizationSlug, slug);
    project.describe(requireName(name, NAME_LENGTH), WebAddresses.optional(repoUrl));
    return project;
  }

  /**
   * Zwraca projekt organizacji.
   *
   * @param organizationSlug slug organizacji
   * @param slug slug projektu
   * @return projekt
   * @throws ResourceNotFoundException gdy organizacja lub projekt nie istnieje
   */
  @Transactional(readOnly = true)
  public Project getProject(String organizationSlug, String slug) {
    Organization organization = get(organizationSlug);
    String normalized = Slugs.normalize(slug);
    return projects
        .findByOrganizationAndSlug(organization, normalized == null ? "" : normalized)
        .orElseThrow(() ->
            new ResourceNotFoundException(
                "Organizacja %s nie ma projektu %s.".formatted(organization.getCode(), slug)));
  }

  /** Projekty organizacji w kolejności nazw. */
  @Transactional(readOnly = true)
  public List<Project> projects(String organizationSlug) {
    return projects.findByOrganizationOrderByNameAsc(get(organizationSlug));
  }

  private static String requireName(String name, int max) {
    if (name == null || name.isBlank()) {
      throw new RuleViolationException("Nazwa nie może być pusta.");
    }
    String stripped = name.strip();
    if (stripped.length() > max) {
      throw new RuleViolationException("Nazwa może mieć najwyżej " + max + " znaków.");
    }
    return stripped;
  }

  private static String optionalText(String text) {
    if (text == null || text.isBlank()) {
      return null;
    }
    String stripped = text.strip();
    if (stripped.length() > DESCRIPTION_LENGTH) {
      throw new RuleViolationException(
          "Opis może mieć najwyżej " + DESCRIPTION_LENGTH + " znaków.");
    }
    return stripped;
  }
}
