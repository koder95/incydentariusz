package pl.koder95.incydentariusz.taxonomy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static pl.koder95.incydentariusz.TestData.uniqueSlug;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.testcontainers.junit.jupiter.Testcontainers;
import pl.koder95.incydentariusz.PostgresTestcontainersConfiguration;
import pl.koder95.incydentariusz.TestData;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.federation.CentralTestConfiguration;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentDetails;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.incident.LeakedData;
import pl.koder95.incydentariusz.incident.RevisionField;
import pl.koder95.incydentariusz.incident.RevisionService;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.taxonomy.CategoryService.CategoryDetails;
import pl.koder95.incydentariusz.taxonomy.CategoryService.CategoryNode;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;
import pl.koder95.incydentariusz.user.Role;

@SpringBootTest
@Import({PostgresTestcontainersConfiguration.class, CentralTestConfiguration.class})
@Testcontainers(disabledWithoutDocker = true)
class CategoryServiceIT {

  @Autowired CategoryService categories;
  @Autowired IncidentService incidents;
  @Autowired RevisionService history;
  @Autowired OrganizationService organizations;
  @Autowired AppUserRepository users;

  AppUser user;
  String org;

  @BeforeEach
  void setUp() {
    user = TestData.user(users, Role.READER);
    org = uniqueSlug();
    organizations.create(org, "Kategorie", user);
    organizations.createGroup(org, "web", "Aplikacje", null);
  }

  @Test
  void dictionaryHasTwoLevelsAndMarksLeaks() {
    List<CategoryNode> tree = categories.tree();
    assertThat(tree).hasSizeGreaterThanOrEqualTo(11);
    assertThat(tree)
        .flatExtracting(CategoryNode::children)
        .hasSizeGreaterThanOrEqualTo(44)
        .allSatisfy(c -> assertThat(c.children()).isEmpty());
    assertThat(tree)
        .extracting(CategoryNode::name)
        .containsSubsequence("Konfiguracja i utrzymanie", "Łańcuch dostaw", "Rekonesans");
    assertThat(tree)
        .flatExtracting(CategoryNode::children)
        .filteredOn(CategoryNode::dataLeak)
        .extracting(CategoryNode::slug)
        .contains("cred-leak", "data-leak", "data-exposure", "data-theft")
        .doesNotContain("data-loss", "phishing");
  }

  @Test
  void createsEditsAndDeletesCategory() {
    String root = uniqueSlug();
    String child = root + "-a";
    categories.create(
        " " + root.toUpperCase() + " ", new CategoryDetails("Główna", " ", "", false));
    categories.create(child, new CategoryDetails("Pod", "Opis", root, true));
    assertThat(node(root).children())
        .containsExactly(new CategoryNode(child, "Pod", "Opis", true, List.of()));

    assertThatThrownBy(() -> categories.create(child, new CategoryDetails("X", null, null, false)))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> categories.create("Zła nazwa", details("X", null)))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> categories.create(uniqueSlug(), details(" ", null)))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> categories.create(uniqueSlug(), details("X", child)))
        .hasMessageContaining("dwa poziomy");
    assertThatThrownBy(() -> categories.update(root, details("X", "access")))
        .hasMessageContaining("dwa poziomy");
    assertThatThrownBy(() -> categories.update(root, details("X", root)))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> categories.update("nie-ma", details("X", null)))
        .isInstanceOf(ResourceNotFoundException.class);
    assertThatThrownBy(() -> categories.delete(root)).hasMessageContaining("podkategorie");

    categories.update(child, details("Samodzielna", null));
    assertThat(node(child).name()).isEqualTo("Samodzielna");
    categories.delete(child);
    categories.delete(root);
    assertThat(categories.tree()).extracting(CategoryNode::slug).doesNotContain(root, child);
  }

  @Test
  void usedCategoryStaysAndRenamingItIsNotAnIncidentChange() {
    String slug = uniqueSlug();
    categories.create(slug, new CategoryDetails("Dawna", null, null, true));
    IncidentId id = create(Set.of(slug), Set.of(LeakedData.HEALTH), null);
    assertThat(categories.usage()).containsEntry(slug, 1L);
    assertThatThrownBy(() -> categories.delete(slug)).hasMessageContaining("nie można jej usunąć");
    assertThatThrownBy(() -> categories.update(slug, details("Nowa", null)))
        .hasMessageContaining("rodzaj danych");

    categories.update(slug, new CategoryDetails("Nowa", null, null, true));
    incidents.update(id, content(Set.of(slug), Set.of(LeakedData.HEALTH), null), false, user);
    Incident incident = incidents.get(id);
    assertThat(incident.getCategories()).extracting(Category::getName).containsExactly("Nowa");
    assertThat(history.latest(incident)).hasSize(1);
  }

  @Test
  void leakedDataNeedsLeakCategoryAndIsKeptInHistory() {
    assertThatThrownBy(() -> create(Set.of("phishing"), Set.of(LeakedData.HEALTH), null))
        .hasMessageContaining("wycieku danych");
    assertThatThrownBy(() -> create(Set.of("data-leak"), Set.of(LeakedData.OTHER), null))
        .hasMessageContaining("inne dane");
    assertThatThrownBy(() -> create(Set.of("data-leak"), Set.of(), "około 200 osób"))
        .isInstanceOf(RuleViolationException.class);

    // Rodzaj danych nie jest wymagany: na początku bywa nieznany.
    IncidentId id = create(Set.of("data-leak"), Set.of(), null);
    Set<LeakedData> kinds = Set.of(LeakedData.HEALTH, LeakedData.CONTACT);
    incidents.update(id, content(Set.of("data-leak"), kinds, "200 osób"), false, user);
    incidents.update(id, content(Set.of("data-leak"), kinds, "200 osób"), false, user);
    Incident incident = incidents.get(id);
    assertThat(incident.getLeakedData()).containsExactlyInAnyOrderElementsOf(kinds);
    assertThat(incident.getLeakedDataNote()).isEqualTo("200 osób");
    assertThat(history.latest(incident)).hasSize(2);
    assertThat(history.latest(incident).getFirst().changed())
        .containsExactly(RevisionField.LEAKED_DATA);

    incidents.update(id, content(Set.of("phishing"), Set.of(), null), false, user);
    assertThat(incidents.get(id).getLeakedData()).isEmpty();
  }

  private static CategoryDetails details(String name, String parent) {
    return new CategoryDetails(name, null, parent, false);
  }

  private CategoryNode node(String slug) {
    return categories.tree().stream().filter(n -> n.slug().equals(slug)).findFirst().orElseThrow();
  }

  private IncidentId create(Set<String> slugs, Set<LeakedData> kinds, String note) {
    return IncidentId.parse(
        incidents.create(org, "web", content(slugs, kinds, note), user).getPublicId());
  }

  private static IncidentDetails content(Set<String> slugs, Set<LeakedData> kinds, String note) {
    return new IncidentDetails(
        "Tytuł",
        null,
        null,
        null,
        null,
        null,
        Severity.HIGH,
        null,
        Instant.parse("2026-01-01T10:00:00Z"),
        null,
        slugs,
        Set.of(),
        kinds,
        note);
  }
}
