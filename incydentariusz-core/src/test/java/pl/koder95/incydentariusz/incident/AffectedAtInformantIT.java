package pl.koder95.incydentariusz.incident;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static pl.koder95.incydentariusz.TestData.uniqueSlug;

import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.testcontainers.junit.jupiter.Testcontainers;
import pl.koder95.incydentariusz.PostgresTestcontainersConfiguration;
import pl.koder95.incydentariusz.TestData;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.federation.AssignedOrganizations;
import pl.koder95.incydentariusz.federation.InformantService;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;
import pl.koder95.incydentariusz.user.Role;

/** Instancja informatora: potwierdzenie można wycofać, a decyzje centrali nie są dostępne. */
@SpringBootTest(properties = "incydentariusz.mode=INFORMANT")
@Import(PostgresTestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class AffectedAtInformantIT {

  @Autowired AffectedService affected;
  @Autowired IncidentService incidents;
  @Autowired OrganizationService organizations;
  @Autowired AppUserRepository users;

  @Autowired InformantService informants;
  @Autowired AssignedOrganizations assigned;

  /** Rejestr informatorów prowadzi tylko centrala. */
  @Test
  void registryOfInformantsIsUnavailable() {
    AppUser user = TestData.user(users, Role.ADMIN);
    var operator = organizations.create(uniqueSlug(), "Operator", user);
    organizations.createInformantGroup(operator.getSlug());
    assertThat(informants.isAvailable()).isFalse();
    assertThat(informants.list()).isEmpty();
    assertThat(assigned.ids()).isEmpty();
    assertThatThrownBy(() -> informants.register(operator, "X", "https://x.example", null))
        .isInstanceOf(ResourceNotFoundException.class);
  }

  @Test
  void confirmationCanBeWithdrawnAndCentralDecisionsAreUnavailable() {
    AppUser user = TestData.user(users, Role.READER);
    String owner = uniqueSlug();
    String other = uniqueSlug();
    organizations.create(owner, "Właściciel", user);
    organizations.createGroup(owner, "web", "Aplikacje", null);
    var target = organizations.create(other, "Wskazana", user);
    IncidentDetails details =
        new IncidentDetails(
            "Incydent",
            null,
            null,
            null,
            null,
            null,
            Severity.LOW,
            null,
            Instant.now(),
            null,
            Set.of(),
            Set.of(other));
    IncidentId id = incidents.create(owner, "web", details, user).getIncidentId();
    incidents.changeStatus(id, IncidentStatus.PUBLISHED, user);
    long link = affected.of(target).getFirst().getId();

    affected.decide(target, link, true, user);
    affected.decide(target, link, false, user);
    assertThat(affected.of(target).getFirst().getStatus()).isEqualTo(AffectedStatus.REJECTED);

    assertThat(affected.isModerated()).isFalse();
    assertThatThrownBy(affected::forModeration).isInstanceOf(ResourceNotFoundException.class);
    assertThatThrownBy(() -> affected.moderate(link, AffectedDecision.SEVER, user))
        .isInstanceOf(ResourceNotFoundException.class);
    assertThatThrownBy(() -> affected.requestHide(target, link, null))
        .isInstanceOf(ResourceNotFoundException.class);
  }
}
