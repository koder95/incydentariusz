package pl.koder95.incydentariusz.federation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static pl.koder95.incydentariusz.TestData.uniqueSlug;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;
import pl.koder95.incydentariusz.PostgresTestcontainersConfiguration;
import pl.koder95.incydentariusz.TestData;
import pl.koder95.incydentariusz.access.AccessPolicy;
import pl.koder95.incydentariusz.common.ForbiddenException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.incident.AffectedDecision;
import pl.koder95.incydentariusz.incident.AffectedRuling;
import pl.koder95.incydentariusz.incident.AffectedService;
import pl.koder95.incydentariusz.incident.DiagnosisService;
import pl.koder95.incydentariusz.incident.HideRequest;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentDetails;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.incident.IocType;
import pl.koder95.incydentariusz.incident.LeakedData;
import pl.koder95.incydentariusz.incident.RevisionService;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;
import pl.koder95.incydentariusz.user.Role;
import pl.koder95.incydentariusz.vulnerability.RemediationService;
import pl.koder95.incydentariusz.vulnerability.RemediationStatus;
import pl.koder95.incydentariusz.vulnerability.VulnerabilityKind;

/** Przyjmowanie incydentów informatora przez centralę. */
@SpringBootTest
@Import({PostgresTestcontainersConfiguration.class, CentralTestConfiguration.class})
@Testcontainers(disabledWithoutDocker = true)
class IncidentReceptionIT {

  @Autowired IncidentReception reception;
  @Autowired InformantService informants;
  @Autowired IncidentService incidents;
  @Autowired DiagnosisService diagnosis;
  @Autowired RemediationService remediation;
  @Autowired RevisionService revisions;
  @Autowired AffectedService affected;
  @Autowired AccessPolicy access;
  @Autowired OrganizationService organizations;
  @Autowired AppUserRepository users;
  @Autowired JdbcClient jdbc;

  AppUser user;
  AppUser admin;
  Informant informant;
  String org;
  IncidentId id;

  @BeforeEach
  void setUp() {
    user = TestData.user(users, Role.READER);
    admin = TestData.user(users, Role.ADMIN);
    informant = informant();
    org = uniqueSlug();
    organizations.create(org, "Gmina", user);
    informants.assign(informant.getCode(), org);
    id = new IncidentId(org, "web", 2026, 7);
  }

  @Test
  void revisionsAreIdempotentAndOrdered() {
    assertThat(receive(message(2))).isTrue();
    assertThat(incidents.get(id).getTitle()).isEqualTo("Tytuł 2");
    assertThat(receive(message(2))).isFalse();
    assertThatThrownBy(() -> receive(message(1))).isInstanceOf(StaleRevisionException.class);
    assertThat(incidents.get(id).getTitle()).isEqualTo("Tytuł 2");
    assertThat(receive(message(3))).isTrue();
    assertThat(incidents.get(id).getTitle()).isEqualTo("Tytuł 3");
    assertThat(incidents.get(id).isReceived()).isTrue();
    assertThat(reception.latest(informant, 5))
        .extracting(IncidentReception.Received::revision)
        .containsExactly(3);
  }

  /** Blokada w centrali nie znika, gdy informator przyśle następną rewizję (R-LAW-7). */
  @Test
  void blockSurvivesNextRevisions() {
    receive(message(1));
    incidents.block(id, "Dane osobowe w opisie");
    assertThat(receive(message(2))).isTrue();
    Incident incident = incidents.get(id);
    assertThat(incident.getTitle()).isEqualTo("Tytuł 2");
    assertThat(incident.isBlocked()).isTrue();
    assertThat(access.canView(null, incident)).isFalse();
    assertThat(access.canView(user, incident)).isTrue();
    incidents.unblock(id);
    assertThat(access.canView(null, incidents.get(id))).isTrue();
  }

  /** Centrala nie zna kategorii wycieku od informatora, ale rodzaj danych zostaje. */
  @Test
  void leakedDataIsReceivedAndDisappearsWithHistory() {
    receive(new Msg().leaked(LeakedData.HEALTH, LeakedData.CONTACT).build());
    assertThat(incidents.get(id).getLeakedData())
        .containsExactlyInAnyOrder(LeakedData.CONTACT, LeakedData.HEALTH);
    receive(message(2));
    assertThat(incidents.get(id).getLeakedData()).isEmpty();
    assertThat(
            jdbc.sql(
                    "select count(*) from incident_revision r join incident i on i.id ="
                        + " r.incident_id where i.public_id = ? and r.snapshot like '%HEALTH%'")
                .param(id.format())
                .query(Integer.class)
                .single())
        .isZero();
  }

  @Test
  void onlyAssignedOrganizationsAndPublishedIncidentsAreAccepted() {
    Informant other = informant();
    assertThatThrownBy(() -> reception.receive(other, id, message(1)))
        .isInstanceOf(ForbiddenException.class);
    // Treść i identyfikator muszą wskazywać tę samą organizację.
    assertThatThrownBy(
            () -> reception.receive(informant, new IncidentId("acme", "web", 2026, 1), message(1)))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> receive(new Msg().status(IncidentStatus.DRAFT).build()))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> receive(new Msg().title(" ").build()))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> receive(new Msg().vulnerability("CVE-2026-1\"><script>").build()))
        .isInstanceOf(RuleViolationException.class);
    assertThat(incidents.find(id)).isEmpty();
  }

  @Test
  void receivedIncidentIsReadOnlyEvenForAdministrator() {
    receive(message(1));
    Incident incident = incidents.get(id);
    for (AppUser who : List.of(user, admin)) {
      assertThat(access.canEdit(who, incident)).isFalse();
      assertThat(access.canAttach(who, incident)).isFalse();
      assertThat(access.canChangeStatus(who, incident)).isFalse();
      assertThat(access.canManageVulnerabilities(who, incident)).isFalse();
    }
    assertThat(access.canView(null, incident)).isTrue();
    informants.unassign(informant.getCode(), org);
    organizations.createGroup(org, "ops", "Ops", null);
    Incident local =
        incidents.create(
            org,
            "web",
            new IncidentDetails(
                "Lokalny", null, null, Severity.LOW, null, Instant.now(), null, Set.of()),
            user);
    assertThat(access.canEdit(user, local)).isTrue();
    assertThat(access.canChangeStatus(user, local)).isTrue();
  }

  @Test
  void reassigningIsPossibleUntilCentralGivesItsOwnNumber() {
    receive(message(1));
    informants.unassign(informant.getCode(), org);
    assertThatThrownBy(() -> receive(message(2))).isInstanceOf(ForbiddenException.class);
    assertThatThrownBy(() -> informants.assign(informant().getCode(), org))
        .isInstanceOf(RuleViolationException.class);
    informants.assign(informant.getCode(), org);
    assertThat(receive(message(2))).isTrue();

    informants.unassign(informant.getCode(), org);
    int year = java.time.Year.now().getValue();
    Incident local =
        incidents.create(
            org,
            "web",
            new IncidentDetails(
                "Lokalny", null, null, Severity.LOW, null, Instant.now(), null, Set.of()),
            user);
    assertThat(local.getIncidentId().number()).isEqualTo(year == 2026 ? 8 : 1);
    assertThatThrownBy(() -> informants.assign(informant.getCode(), org))
        .isInstanceOf(RuleViolationException.class);
  }

  @Test
  void hidingDetailsRemovesThemAlsoFromHistory() {
    receive(new Msg().description("SEKRET-1").vulnerability("CVE-2026-1234").build());
    receive(new Msg().revision(2).description("SEKRET-2").ioc("zly.example").build());
    receive(new Msg().revision(3).description("SEKRET-3").ioc("zly.example").build());
    assertThat(revisions.latest(incidents.get(id))).hasSize(3);
    assertThat(remediation.report(incidents.get(id))).isEmpty();

    receive(new Msg().revision(4).build());
    Incident incident = incidents.get(id);
    assertThat(incident.getDescriptionMd()).isNull();
    assertThat(diagnosis.of(incident).iocs()).isEmpty();
    assertThat(revisions.latest(incident)).hasSize(1);
    assertThat(revisions.latestPublic(incident)).isEmpty();
    assertThat(
            jdbc.sql(
                    """
                    select count(*) from incident_revision
                    where incident_id = :id and snapshot like '%SEKRET%'
                    """)
                .param("id", incident.getId())
                .query(Long.class)
                .single())
        .isZero();
  }

  @Test
  void centralRulesOnLinksAndTheyDoNotComeBack() {
    String foreign = uniqueSlug();
    organizations.create(foreign, "Obca", user);
    String own = uniqueSlug();
    organizations.create(own, "Prowadzona", user);
    informants.assign(informant.getCode(), own);
    receive(new Msg().affected(foreign, own, "nieznana").build());
    assertThat(rulings())
        .extracting(AffectedRuling::reference, AffectedRuling::state)
        .containsExactlyInAnyOrder(
            tuple(foreign, AffectedRuling.State.PENDING),
            // Tę organizację prowadzi ten sam informator, więc jej potwierdzenie wystarczy.
            tuple(own, AffectedRuling.State.CONFIRMED));
    assertThat(affected.of(organizations.get(foreign)).getFirst().isPublic()).isFalse();

    Instant asked =
        Instant.now().minusSeconds(60).truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
    receive(new Msg().revision(2).request(asked).affected(foreign, own).build());
    long link = affected.of(organizations.get(foreign)).getFirst().getId();
    affected.moderate(link, AffectedDecision.DECLINE_HIDE, admin);
    receive(new Msg().revision(3).request(asked).affected(foreign, own).build());
    assertThat(ruling(foreign).hideRequest()).isEqualTo(HideRequest.DECLINED);
    receive(new Msg().revision(4).request(asked.plusSeconds(1)).affected(foreign, own).build());
    assertThat(ruling(foreign).hideRequest()).isEqualTo(HideRequest.PENDING);

    affected.moderate(link, AffectedDecision.SEVER, admin);
    assertThat(ruling(foreign).state()).isEqualTo(AffectedRuling.State.SEVERED);
    // Informator jeszcze nie wie, więc przysyła zerwane powiązanie.
    receive(new Msg().revision(5).affected(foreign, own).build());
    assertThat(ruling(foreign).state()).isEqualTo(AffectedRuling.State.SEVERED);
    assertThat(affected.of(organizations.get(foreign))).isEmpty();
    receive(new Msg().revision(6).affected(own).build());
    assertThat(rulings()).extracting(AffectedRuling::reference).containsExactly(own);
    // Ponowne wskazanie wymaga nowego potwierdzenia.
    receive(new Msg().revision(7).affected(foreign, own).build());
    assertThat(ruling(foreign).state()).isEqualTo(AffectedRuling.State.PENDING);
    // Inny informator nie widzi cudzych decyzji.
    assertThat(reception.sync(informant()).rulings()).isEmpty();
  }

  private List<AffectedRuling> rulings() {
    return reception.sync(informant).rulings();
  }

  private AffectedRuling ruling(String reference) {
    return rulings().stream()
        .filter(r -> r.reference().equals(reference))
        .findFirst()
        .orElseThrow();
  }

  private boolean receive(IncidentMessage message) {
    return reception.receive(informant, id, message);
  }

  private Informant informant() {
    Organization operator = organizations.create(uniqueSlug(), "Operator", user);
    organizations.createInformantGroup(operator.getSlug());
    Informant created =
        informants.register(operator, "Informator", "https://inf.example", null).informant();
    return informants.activate(created.getCode());
  }

  private IncidentMessage message(int revision) {
    return new Msg().revision(revision).title("Tytuł " + revision).build();
  }

  private final class Msg {
    int revision = 1;
    String title = "Tytuł";
    String description;
    IncidentStatus status = IncidentStatus.RESOLVED;
    List<IncidentMessage.Ioc> iocs = List.of();
    List<String> references = List.of();
    Instant request;
    IncidentMessage.Report report;

    Msg revision(int value) {
      revision = value;
      return this;
    }

    Msg title(String value) {
      title = value;
      return this;
    }

    Msg description(String value) {
      description = value;
      return this;
    }

    Msg status(IncidentStatus value) {
      status = value;
      return this;
    }

    List<LeakedData> leaked = List.of();

    Msg leaked(LeakedData... kinds) {
      leaked = List.of(kinds);
      return this;
    }

    Msg ioc(String domain) {
      iocs = List.of(new IncidentMessage.Ioc(IocType.DOMAIN, domain, null));
      return this;
    }

    Msg affected(String... values) {
      references = List.of(values);
      return this;
    }

    Msg request(Instant at) {
      request = at;
      return this;
    }

    Msg vulnerability(String cve) {
      report =
          new IncidentMessage.Report(
              Instant.now(),
              "Raport",
              List.of(
                  new IncidentMessage.Vulnerability(
                      VulnerabilityKind.CVE,
                      cve,
                      "Luka",
                      null,
                      RemediationStatus.REMEDIATED,
                      "1.2",
                      null)));
      return this;
    }

    IncidentMessage build() {
      Instant now = Instant.now();
      return new IncidentMessage(
          revision,
          org,
          new IncidentMessage.Named("web", "Aplikacje"),
          null,
          title,
          "Podsumowanie",
          Severity.HIGH,
          status,
          now.minusSeconds(3600),
          null,
          null,
          null,
          now.minusSeconds(60),
          null,
          now,
          List.of("phishing", "nieznana-kategoria"),
          false,
          description,
          null,
          null,
          null,
          leaked,
          null,
          List.of(),
          iocs,
          List.of(),
          references.stream()
              .map(r ->
                  new IncidentMessage.Affected(
                      r, null, false, r.equals(references.getFirst()) ? request : null, null))
              .toList(),
          report,
          null);
    }
  }
}
