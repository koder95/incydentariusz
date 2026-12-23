package pl.koder95.incydentariusz.federation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static pl.koder95.incydentariusz.TestData.uniqueSlug;

import jakarta.validation.ConstraintViolationException;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;
import pl.koder95.incydentariusz.PostgresTestcontainersConfiguration;
import pl.koder95.incydentariusz.TestData;
import pl.koder95.incydentariusz.common.DomainException;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.incident.IncidentDetails;
import pl.koder95.incydentariusz.incident.LeakedData;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.organization.IncidentGroup;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;
import pl.koder95.incydentariusz.user.Role;

@SpringBootTest
@Import({PostgresTestcontainersConfiguration.class, CentralTestConfiguration.class})
@Testcontainers(disabledWithoutDocker = true)
class IncidentRequestsIT {

  @Autowired IncidentRequests requests;
  @Autowired InformantService informants;
  @Autowired OrganizationService organizations;
  @Autowired AppUserRepository users;
  @Autowired JdbcClient jdbc;

  AppUser user;
  Informant informant;
  Informant other;
  String org;

  @BeforeEach
  void setUp() {
    user = TestData.user(users, Role.READER);
    informant = informant();
    other = informant();
    org = uniqueSlug();
    organizations.create(org, "Gmina", user);
    organizations.createGroup(org, "web", "Strony", null);
    informants.assign(informant.getCode(), org);
  }

  @Test
  void onlyAssignedInformantFetchesAndAnswers() {
    UUID id = submit("web", details("Tytuł", "phishing"));
    assertThat(requests.pending(informant)).isEqualTo(1);
    assertThat(requests.pending(other)).isZero();
    assertThat(requests.fetch(other).requests()).isEmpty();
    IncidentRequest.Answer accepted = accepted("INC-" + org.toUpperCase() + "-WEB-2026-0001");
    // Niepobrane i cudze żądanie wyglądają jak nieistniejące.
    for (Informant who : List.of(informant, other)) {
      assertThatThrownBy(() -> requests.answer(who, id, accepted))
          .isInstanceOf(ResourceNotFoundException.class);
    }
    assertThat(requests.fetch(informant).requests())
        .singleElement()
        .satisfies(r -> {
          assertThat(r.id()).isEqualTo(id);
          assertThat(r.group()).isEqualTo("web");
          assertThat(r.detailsHidden()).isTrue();
          assertThat(r.details()).isEqualTo(details("Tytuł", "phishing"));
        });
    // Bez odpowiedzi żądanie wraca, ale nie można go już wycofać.
    assertThat(requests.fetch(informant).requests()).hasSize(1);
    assertThatThrownBy(() -> requests.remove(id)).isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> requests.answer(other, id, accepted))
        .isInstanceOf(ResourceNotFoundException.class);
    for (String wrong :
        List.of("INC-OBCA-WEB-2026-0001", "INC-" + org.toUpperCase() + "-OPS-2026-0001", "x")) {
      assertThatThrownBy(() -> requests.answer(informant, id, accepted(wrong)))
          .isInstanceOf(RuleViolationException.class);
    }

    requests.answer(informant, id, accepted);
    requests.answer(informant, id, accepted);
    assertThatThrownBy(() ->
            requests.answer(informant, id, accepted("INC-" + org.toUpperCase() + "-WEB-2026-0002")))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> requests.answer(informant, id, refused("Nie", List.of())))
        .isInstanceOf(RuleViolationException.class);
    IncidentRequests.Entry entry = requests.find(id).orElseThrow();
    assertThat(entry.state()).isEqualTo(RequestState.ACCEPTED);
    assertThat(entry.publicId()).isEqualTo(accepted.publicId());
    // Treść i tytuł znikają z centrali razem z przyjęciem.
    assertThat(entry.title()).isNull();
    assertThat(
            jdbc.sql("select count(*) from incident_request where id = ? and content is null")
                .param(id)
                .query(Integer.class)
                .single())
        .isEqualTo(1);
    assertThat(requests.pending(informant)).isZero();
  }

  @Test
  void refusedRequestKeepsContentAndIsReplaced() {
    UUID id = submit("web", details("Tytuł", "phishing"));
    requests.fetch(informant);
    assertThatThrownBy(() -> requests.answer(informant, id, refused(" ", List.of())))
        .isInstanceOf(RuleViolationException.class);
    requests.answer(
        informant,
        id,
        refused(
            "Wybierz inną grupę",
            List.of(
                new IncidentRequest.Group("ops", "Infrastruktura"),
                new IncidentRequest.Group("web", "Strony"),
                new IncidentRequest.Group("inf", "Informatorzy"),
                new IncidentRequest.Group("zła grupa", "x"),
                new IncidentRequest.Group("pusta", " "))));
    assertThat(organizations.groups(org))
        .extracting(IncidentGroup::getSlug)
        .containsExactly("ops", "web");
    assertThat(requests.refused(id).orElseThrow().details().title()).isEqualTo("Tytuł");
    UUID corrected =
        requests.submit(org, "ops", details("Poprawiony", "phishing"), false, user, id);
    assertThat(requests.find(id)).isEmpty();
    assertThat(requests.of(List.of(organizations.get(org).getId())))
        .extracting(IncidentRequests.Entry::id)
        .containsExactly(corrected);
    requests.remove(corrected);
    assertThat(requests.pending(informant)).isZero();
  }

  @Test
  void contentIsCheckedBeforeWaiting() {
    assertThatThrownBy(() -> submit("nie-ma", details("T", "phishing")))
        .isInstanceOf(DomainException.class);
    // Grupy można nie podać tylko wtedy, gdy centrala żadnej nie zna.
    assertThatThrownBy(() -> submit("", details("T", "phishing")))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> submit("web", details(" ", "phishing")))
        .isInstanceOf(ConstraintViolationException.class);
    assertThatThrownBy(() -> submit("web", details("T", "nie-ma-takiej")))
        .isInstanceOf(DomainException.class);
    assertThatThrownBy(() ->
            submit(
                "web",
                new IncidentDetails(
                    "T",
                    null,
                    null,
                    null,
                    null,
                    null,
                    Severity.LOW,
                    null,
                    Instant.now(),
                    null,
                    Set.of("phishing"),
                    Set.of(),
                    Set.of(LeakedData.HEALTH),
                    null)))
        .isInstanceOf(RuleViolationException.class);
    assertThat(requests.pending(informant)).isZero();
    organizations.archiveGroup(org, "web");
    submit("", details("T", "phishing"));
    assertThat(requests.fetch(informant).requests().getFirst().group()).isNull();
  }

  @Test
  void unassigningRefusesOnlyRequestsNobodyTook() {
    UUID taken = submit("web", details("Pobrane", "phishing"));
    requests.fetch(informant);
    UUID waiting = submit("web", details("Czeka", "phishing"));
    informants.unassign(informant.getCode(), org);
    assertThat(requests.find(waiting).orElseThrow().state()).isEqualTo(RequestState.REFUSED);
    assertThat(requests.find(taken).orElseThrow().state()).isEqualTo(RequestState.WAITING);
    assertThatThrownBy(() -> submit("web", details("Nowe", "phishing")))
        .isInstanceOf(RuleViolationException.class);
    informants.assign(other.getCode(), org);
    assertThat(requests.pending(other)).isZero();
    assertThat(requests.fetch(informant).requests())
        .extracting(IncidentRequest::id)
        .containsExactly(taken);
  }

  private UUID submit(String group, IncidentDetails details) {
    return requests.submit(org, group, details, true, user, null);
  }

  private static IncidentDetails details(String title, String category) {
    return new IncidentDetails(
        title,
        "Podsumowanie",
        "Opis",
        Severity.HIGH,
        null,
        Instant.parse("2026-01-01T10:00:00Z"),
        null,
        Set.of(category));
  }

  private static IncidentRequest.Answer accepted(String publicId) {
    return new IncidentRequest.Answer(publicId, null, List.of());
  }

  private static IncidentRequest.Answer refused(String note, List<IncidentRequest.Group> groups) {
    return new IncidentRequest.Answer(null, note, groups);
  }

  private Informant informant() {
    Organization operator = organizations.create(uniqueSlug(), "Operator", user);
    organizations.createInformantGroup(operator.getSlug());
    Informant created =
        informants.register(operator, "Informator", "https://inf.example", null).informant();
    return informants.activate(created.getCode());
  }
}
