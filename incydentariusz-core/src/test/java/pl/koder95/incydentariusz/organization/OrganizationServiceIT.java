package pl.koder95.incydentariusz.organization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static pl.koder95.incydentariusz.TestData.uniqueSlug;

import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.testcontainers.junit.jupiter.Testcontainers;
import pl.koder95.incydentariusz.PostgresTestcontainersConfiguration;
import pl.koder95.incydentariusz.TestData;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.incident.IncidentDetails;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;
import pl.koder95.incydentariusz.user.Role;

@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class OrganizationServiceIT {

  @Autowired OrganizationService organizations;
  @Autowired ReservedSlugService reservedSlugs;
  @Autowired IncidentService incidents;
  @Autowired AppUserRepository users;

  AppUser serviceOwner;
  AppUser alice;
  AppUser bob;

  @BeforeEach
  void setUp() {
    serviceOwner = users.findByServiceOwnerTrue().orElseThrow();
    alice = TestData.user(users, Role.ANALYST);
    bob = TestData.user(users, Role.READER);
  }

  @Test
  void ownerEmailIsFixedDespiteConfiguration() {
    assertThat(serviceOwner.getEmail()).isEqualTo("kontakt@koder95.pl");
    assertThat(serviceOwner.getRole()).isEqualTo(Role.ADMIN);
  }

  @Test
  void mainInformantIsAdministratorWithoutOwnerRights() {
    AppUser informant = users.findByEmail("informator@example.test").orElseThrow();
    assertThat(informant.getRole()).isEqualTo(Role.ADMIN);
    assertThat(informant.isServiceOwner()).isFalse();
    assertThatThrownBy(() -> organizations.create("konf", "Konferencja", informant))
        .isInstanceOf(RuleViolationException.class)
        .hasMessageContaining("zastrzeżony");
  }

  @Test
  void acmeAndKdrAreSeededForServiceOwner() {
    assertThat(organizations.get("ACME").isVerified()).isTrue();
    assertThat(organizations.get("kdr").getOwner()).isNull();
    assertThat(reservedSlugs.list()).extracting(ReservedSlug::getSlug).contains("acme", "kdr");
  }

  @Test
  void reservedSlugsAreRejectedForOthersRegardlessOfCase() {
    assertThatThrownBy(() -> organizations.create("ACME", "Podróbka", alice))
        .isInstanceOf(RuleViolationException.class)
        .hasMessageContaining("zastrzeżony");
    assertThatThrownBy(() -> organizations.create("Konf", "Konferencja", alice))
        .isInstanceOf(RuleViolationException.class)
        .hasMessageContaining("zastrzeżony");
  }

  @Test
  void configuredSlugCanBeUsedByServiceOwner() {
    assertThat(organizations.create("konf", "Konferencja", serviceOwner).getSlug())
        .isEqualTo("konf");
  }

  @Test
  void databaseReservationIsHonoured() {
    String slug = uniqueSlug();
    reservedSlugs.reserve(slug, alice, "test");
    assertThatThrownBy(() -> organizations.create(slug, "Obca", bob))
        .isInstanceOf(RuleViolationException.class);
    assertThat(organizations.create(slug, "Własna", alice).getOwner().getId())
        .isEqualTo(alice.getId());
  }

  @Test
  void cannotReserveSlugOfSomeoneElsesOrganization() {
    String slug = uniqueSlug();
    organizations.create(slug, "Organizacja Boba", bob);
    assertThatThrownBy(() -> reservedSlugs.reserve(slug, alice, null))
        .isInstanceOf(RuleViolationException.class);
    assertThatCode(() -> reservedSlugs.reserve(slug, bob, null)).doesNotThrowAnyException();
  }

  @Test
  void duplicateSlugIsRejected() {
    String slug = uniqueSlug();
    organizations.create(slug, "Pierwsza", alice);
    assertThatThrownBy(() -> organizations.create(slug.toUpperCase(), "Druga", bob))
        .isInstanceOf(RuleViolationException.class)
        .hasMessageContaining("zajęty");
  }

  @Test
  void groupSlugsAreUniquePerOrganization() {
    String first = uniqueSlug();
    String second = uniqueSlug();
    organizations.create(first, "Pierwsza", alice);
    organizations.create(second, "Druga", alice);
    organizations.createGroup(first, "web", "Aplikacje webowe", null);
    assertThatThrownBy(() -> organizations.createGroup(first, "WEB", "Duplikat", null))
        .isInstanceOf(RuleViolationException.class);
    assertThatCode(() -> organizations.createGroup(second, "web", "Inna organizacja", null))
        .doesNotThrowAnyException();
    assertThatThrownBy(() -> organizations.createGroup(first, "web-app", "Z myślnikiem", null))
        .isInstanceOf(RuleViolationException.class);
  }

  @Test
  void slugsAreFrozenOnceIncidentsExist() {
    String slug = uniqueSlug();
    organizations.create(slug, "Organizacja", alice);
    organizations.createGroup(slug, "ops", "Operacje", null);

    String renamed = uniqueSlug();
    organizations.changeSlug(slug, renamed, alice);
    organizations.changeGroupSlug(renamed, "ops", "infra");

    incidents.create(renamed, "infra", details(), alice);

    assertThatThrownBy(() -> organizations.changeSlug(renamed, uniqueSlug(), alice))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> organizations.changeGroupSlug(renamed, "infra", "ops"))
        .isInstanceOf(RuleViolationException.class)
        .hasMessageContaining("zarchiwizować");
    assertThat(organizations.archiveGroup(renamed, "infra").isArchived()).isTrue();
  }

  @Test
  void projectsBelongToTheirOrganization() {
    String slug = uniqueSlug();
    organizations.create(slug, "Organizacja", alice);
    organizations.createProject(slug, "Sklep-WWW", "Sklep internetowy", null);
    assertThat(organizations.projects(slug)).extracting("slug").containsExactly("sklep-www");
    assertThatThrownBy(() -> organizations.createProject(slug, "sklep-www", "Duplikat", null))
        .isInstanceOf(RuleViolationException.class);
  }

  private static IncidentDetails details() {
    return new IncidentDetails(
        "Test", null, null, Severity.LOW, null, null, Instant.now(), null, Set.of());
  }
}
