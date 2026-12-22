package pl.koder95.incydentariusz.dependency;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import pl.koder95.incydentariusz.access.AccessPolicy;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.project.Project;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.vulnerability.RemediationStatus;
import pl.koder95.incydentariusz.vulnerability.VulnerabilityLinking;

/**
 * Zależności projektów i ich CVE/CWE (R-DEP-1, R-DEP-2). To dane zastrzeżone (R-DEP-3): każde
 * użycie tego serwisu musi poprzedzać {@link AccessPolicy#canManageDependencies}, a wyniki nie mogą
 * trafić do publicznych stron, katalogów, powiadomień ani API.
 */
@Service
@Transactional
public class DependencyService {

  private final ProjectDependencyRepository dependencies;
  private final DependencyVulnerabilityRepository links;
  private final VulnerabilityLinking linking;
  private final TransactionTemplate transaction;
  private final Clock clock;

  DependencyService(
      ProjectDependencyRepository dependencies,
      DependencyVulnerabilityRepository links,
      VulnerabilityLinking linking,
      TransactionTemplate transaction,
      Clock clock) {
    this.dependencies = dependencies;
    this.links = links;
    this.linking = linking;
    this.transaction = transaction;
    this.clock = clock;
  }

  /**
   * Zależności projektu w kolejności nazw.
   *
   * @param text fragment nazwy; pusty albo {@code null} oznacza wszystkie
   */
  @Transactional(readOnly = true)
  public Page<ProjectDependency> list(Project project, String text, Pageable pageable) {
    return dependencies.search(project.getId(), text == null ? "" : text.strip(), pageable);
  }

  /**
   * Zwraca zależność projektu.
   *
   * @throws ResourceNotFoundException gdy projekt nie ma takiej zależności
   */
  @Transactional(readOnly = true)
  public ProjectDependency get(Project project, long id) {
    return dependencies
        .findByIdAndProjectId(id, project.getId())
        .orElseThrow(() -> new ResourceNotFoundException("Nie ma takiej zależności."));
  }

  /**
   * Dodaje zależność.
   *
   * @throws RuleViolationException gdy projekt ma już tę zależność w tej wersji
   */
  public ProjectDependency add(Project project, DependencyDetails details) {
    requireUnique(project, details, null);
    return dependencies.save(new ProjectDependency(project, details, clock.instant()));
  }

  /**
   * Poprawia dane zależności; podpięte CVE/CWE zostają.
   *
   * @throws RuleViolationException gdy projekt ma już inną taką zależność
   */
  public ProjectDependency update(Project project, long id, DependencyDetails details) {
    ProjectDependency dependency = get(project, id);
    requireUnique(project, details, id);
    dependency.describe(details, clock.instant());
    return dependency;
  }

  /** Usuwa zależność razem z podpiętymi do niej CVE/CWE. */
  public void delete(Project project, long id) {
    dependencies.delete(get(project, id));
  }

  /** CVE/CWE zależności według ich identyfikatorów: najpierw CVE, potem CWE. */
  @Transactional(readOnly = true)
  public Map<Long, List<DependencyVulnerability>> entries(Collection<ProjectDependency> of) {
    if (of.isEmpty()) {
      return Map.of();
    }
    return links.findByDependencies(of.stream().map(ProjectDependency::getId).toList()).stream()
        .collect(Collectors.groupingBy(v -> v.getDependency().getId()));
  }

  /** CVE/CWE jednej zależności: najpierw CVE, potem CWE. */
  @Transactional(readOnly = true)
  public List<DependencyVulnerability> entries(ProjectDependency dependency) {
    return links.findByDependencies(List.of(dependency.getId()));
  }

  /** CWE przypisane przez NVD do podpiętych CVE, których zależność jeszcze nie ma. */
  @Transactional(readOnly = true)
  public List<VulnerabilityLinking.CweSuggestion> suggestedCwes(ProjectDependency dependency) {
    return linking.suggestedCwes(entries(dependency));
  }

  /**
   * Podpina CVE albo CWE na tych samych zasadach co do incydentu.
   *
   * @throws RuleViolationException gdy identyfikator jest niepoprawny, nieznany albo już podpięty
   */
  @Transactional(propagation = Propagation.SUPPORTS)
  public DependencyVulnerability link(
      Project project,
      long id,
      String reference,
      RemediationStatus status,
      String manualTitle,
      BigDecimal manualCvss) {
    get(project, id);
    // Pobranie z NVD bywa długie, więc dzieje się przed otwarciem transakcji zapisu.
    VulnerabilityLinking.Target target =
        linking.resolve(reference, status, manualTitle, manualCvss);
    return transaction.execute(tx -> {
      ProjectDependency dependency = get(project, id);
      boolean linked =
          target.cve() != null
              ? links.existsByDependencyIdAndCveId(id, target.id())
              : links.existsByDependencyIdAndCweId(id, target.id());
      if (linked) {
        throw new RuleViolationException(target.id() + " jest już podpięty do tej zależności.");
      }
      return links.save(new DependencyVulnerability(dependency, target, status, clock.instant()));
    });
  }

  /**
   * Zmienia stan naprawy wpisu (R-VULN-3).
   *
   * @throws RuleViolationException gdy przejście jest niedozwolone albo brakuje wersji lub notatki
   */
  public DependencyVulnerability change(
      Project project,
      long id,
      long linkId,
      RemediationStatus status,
      String fixedVersion,
      String note,
      AppUser actor) {
    DependencyVulnerability link = own(project, id, linkId);
    link.change(status, fixedVersion, note, actor, clock.instant());
    return link;
  }

  /** Odpina wpis od zależności. */
  public void unlink(Project project, long id, long linkId) {
    links.delete(own(project, id, linkId));
  }

  /**
   * Zależności projektów organizacji, które mają któreś z podanych CVE: podpowiedź dla zespołu
   * incydentu.
   */
  @Transactional(readOnly = true)
  public List<DependencyVulnerability> withCves(
      Organization organization, Collection<String> cveIds) {
    return cveIds.isEmpty()
        ? List.of()
        : links.findByOrganizationAndCves(organization.getId(), cveIds);
  }

  private DependencyVulnerability own(Project project, long id, long linkId) {
    return links
        .findByIdAndDependencyId(linkId, get(project, id).getId())
        .orElseThrow(() -> new ResourceNotFoundException("Nie ma takiego wpisu CVE/CWE."));
  }

  private void requireUnique(Project project, DependencyDetails details, Long except) {
    dependencies
        .findByProjectIdAndEcosystemAndNameAndVersion(
            project.getId(), details.ecosystem(), details.name(), details.version())
        .filter(d -> !d.getId().equals(except))
        .ifPresent(d -> {
          throw new RuleViolationException(
              "Projekt ma już zależność "
                  + details.name()
                  + " w wersji "
                  + details.version()
                  + ".");
        });
  }
}
