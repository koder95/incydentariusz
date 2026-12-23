package pl.koder95.incydentariusz.dependency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static pl.koder95.incydentariusz.TestData.uniqueSlug;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;
import pl.koder95.incydentariusz.PostgresTestcontainersConfiguration;
import pl.koder95.incydentariusz.TestData;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.project.Project;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;
import pl.koder95.incydentariusz.user.Role;
import pl.koder95.incydentariusz.vulnerability.CveEntry;
import pl.koder95.incydentariusz.vulnerability.CveEntryRepository;
import pl.koder95.incydentariusz.vulnerability.RemediationStatus;
import pl.koder95.incydentariusz.vulnerability.VulnerabilityCatalog;

@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class DependencyServiceIT {

  @Autowired DependencyService dependencies;
  @Autowired OrganizationService organizations;
  @Autowired VulnerabilityCatalog catalog;
  @Autowired CveEntryRepository cves;
  @Autowired AppUserRepository users;
  @Autowired JdbcClient jdbc;

  AppUser analyst;
  Project shop;
  Project api;
  String cveId;

  @BeforeEach
  void setUp() {
    analyst = TestData.user(users, Role.READER);
    String org = uniqueSlug();
    organizations.create(org, "Zależna", analyst);
    shop = organizations.createProject(org, "sklep", "Sklep", null);
    api = organizations.createProject(org, "api", "API", null);
    cveId = "CVE-2098-" + ThreadLocalRandom.current().nextInt(100_000, 999_999);
  }

  @Test
  void addsEditsFindsAndDeletes() {
    long id = add(shop, "Log4j-core", "2.14.1").getId();
    assertThatThrownBy(() -> add(shop, " Log4j-core ", "2.14.1"))
        .isInstanceOf(RuleViolationException.class)
        .hasMessageContaining("ma już zależność");
    long newer = add(shop, "Log4j-core", "2.17.1").getId();
    add(api, "Log4j-core", "2.14.1");

    assertThat(names(shop, "LOG4J")).hasSize(2);
    assertThat(names(shop, "%")).isEmpty();
    assertThatThrownBy(() -> dependencies.update(shop, newer, details("Log4j-core", "2.14.1")))
        .isInstanceOf(RuleViolationException.class);
    dependencies.update(shop, id, details("Log4j-core", "[2.0,2.15)"));
    assertThat(dependencies.get(shop, id).getVersion()).isEqualTo("[2.0,2.15)");
    // Zależność innego projektu wygląda jak nieistniejąca.
    assertThatThrownBy(() -> dependencies.delete(api, id))
        .isInstanceOf(ResourceNotFoundException.class);

    dependencies.link(shop, id, "CWE-20", RemediationStatus.SUSPECTED, null, null);
    dependencies.delete(shop, id);
    assertThat(names(shop, "")).containsExactly("Log4j-core");
  }

  @Test
  void validatesDetails() {
    assertThatThrownBy(() -> new DependencyDetails(null, "a", "1", null))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> details(" ", "1")).isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> details("a", "")).isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(
            () -> new DependencyDetails(DependencyEcosystem.NPM, "a", "1", "javascript:alert(1)"))
        .hasMessageContaining("purl");
    assertThat(new DependencyDetails(DependencyEcosystem.NPM, " a ", "1", " pkg:npm/a@1 "))
        .isEqualTo(new DependencyDetails(DependencyEcosystem.NPM, "a", "1", "pkg:npm/a@1"));
  }

  @Test
  void vulnerabilitiesFollowTheSameRulesAsIncidents() {
    ProjectDependency dependency = add(shop, "biblioteka", "1.0");
    long id = dependency.getId();
    long cve =
        dependencies
            .link(shop, id, cveId.toLowerCase(), RemediationStatus.SUSPECTED, "Ręczna", null)
            .getId();
    dependencies.link(shop, id, "cwe-20", RemediationStatus.CONFIRMED, null, null);
    assertThatThrownBy(
            () -> dependencies.link(shop, id, cveId, RemediationStatus.SUSPECTED, null, null))
        .hasMessageContaining("już podpięty");
    assertThatThrownBy(
            () -> dependencies.link(shop, id, "CWE-79x", RemediationStatus.SUSPECTED, null, null))
        .hasMessageContaining("Podaj identyfikator");

    assertThatThrownBy(() -> change(id, cve, RemediationStatus.REMEDIATED, "2.0"))
        .hasMessageContaining("nie można przejść");
    change(id, cve, RemediationStatus.CONFIRMED, null);
    assertThatThrownBy(() -> change(id, cve, RemediationStatus.REMEDIATED, " "))
        .hasMessageContaining("wersję naprawczą");
    change(id, cve, RemediationStatus.REMEDIATED, "2.0");
    assertThat(dependencies.entries(dependency))
        .extracting(v -> v.getRefId(), v -> v.getStatus(), v -> v.getFixedVersion())
        .containsExactly(
            tuple(cveId, RemediationStatus.REMEDIATED, "2.0"),
            tuple("CWE-20", RemediationStatus.CONFIRMED, null));

    long other = add(shop, "inna", "1.0").getId();
    assertThatThrownBy(() -> dependencies.unlink(shop, other, cve))
        .isInstanceOf(ResourceNotFoundException.class);
    dependencies.unlink(shop, id, cve);
    assertThat(dependencies.entries(dependency)).hasSize(1);
  }

  @Test
  void cveOfDependencyIsRefreshedButStaysOutOfTheCatalog() {
    ProjectDependency dependency = add(api, "biblioteka", "1.0");
    dependencies.link(api, dependency.getId(), cveId, RemediationStatus.CONFIRMED, "Tajna", null);
    jdbc.sql("update cve_entry set source = 'NVD', synced_at = null where cve_id = :id")
        .param("id", cveId)
        .update();

    assertThat(cves.findStaleLinked(Instant.now(), Pageable.unpaged()))
        .extracting(CveEntry::getId)
        .contains(cveId);
    // Nawet analityk tej organizacji widzi takie CVE tylko przy zależności (R-DEP-3).
    assertThat(catalog.visibleCves(analyst)).extracting(CveEntry::getId).doesNotContain(cveId);
    assertThat(catalog.suggest(cveId, 10, analyst)).isEmpty();
  }

  @Test
  void findsDependenciesWithTheSameCveOnlyInTheOrganization() {
    link(shop);
    link(api);
    String foreign = uniqueSlug();
    organizations.create(foreign, "Obca", analyst);
    link(organizations.createProject(foreign, "sklep", "Obcy sklep", null));

    assertThat(dependencies.withCves(shop.getOrganization(), List.of(cveId)))
        .extracting(v -> v.getDependency().getProject().getName())
        .containsExactly("API", "Sklep");
    assertThat(dependencies.withCves(shop.getOrganization(), List.of())).isEmpty();
  }

  private void link(Project project) {
    long id = add(project, "biblioteka", "1.0").getId();
    dependencies.link(project, id, cveId, RemediationStatus.CONFIRMED, "Wspólna", null);
  }

  private void change(long id, long link, RemediationStatus status, String version) {
    dependencies.change(shop, id, link, status, version, null, analyst);
  }

  private List<String> names(Project project, String text) {
    return dependencies.list(project, text, Pageable.unpaged()).stream()
        .map(ProjectDependency::getName)
        .toList();
  }

  private ProjectDependency add(Project project, String name, String version) {
    return dependencies.add(project, details(name, version));
  }

  private static DependencyDetails details(String name, String version) {
    return new DependencyDetails(DependencyEcosystem.MAVEN, name, version, null);
  }
}
