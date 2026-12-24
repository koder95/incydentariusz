package pl.koder95.incydentariusz.federation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static pl.koder95.incydentariusz.TestData.uniqueSlug;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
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
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.incident.AffectedRuling;
import pl.koder95.incydentariusz.incident.AffectedService;
import pl.koder95.incydentariusz.incident.DiagnosisService;
import pl.koder95.incydentariusz.incident.HideRequest;
import pl.koder95.incydentariusz.incident.IncidentDetails;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.incident.IocType;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.incident.TimelineEntryType;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;
import pl.koder95.incydentariusz.user.Role;

/** Co i kiedy informator przygotowuje do wysłania centrali. */
@SpringBootTest(properties = "incydentariusz.mode=INFORMANT")
@Import(PostgresTestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class CentralOutboxIT {

  @Autowired CentralOutbox outbox;
  @Autowired IncidentService incidents;
  @Autowired DiagnosisService diagnosis;
  @Autowired AffectedService affected;
  @Autowired OrganizationService organizations;
  @Autowired AppUserRepository users;
  @Autowired JdbcClient jdbc;

  AppUser user;
  String org;
  String other;

  @BeforeEach
  void setUp() {
    user = TestData.user(users, Role.READER);
    org = uniqueSlug();
    other = uniqueSlug();
    organizations.create(org, "Nasza", user);
    organizations.createGroup(org, "web", "Web", null);
    organizations.create(other, "Wskazana", user);
  }

  @Test
  void draftsNeverWaitForSending() {
    IncidentId id = report("TAJNY-OPIS", false);
    assertThat(outbox.due(List.of(org), 10)).isEmpty();
    incidents.changeStatus(id, IncidentStatus.PUBLISHED, user);
    assertThat(outbox.due(List.of(org), 10)).hasSize(1);
    // Cudza organizacja nie jest w ogóle przygotowywana.
    assertThat(outbox.due(List.of(other), 10)).isEmpty();
    assertThat(outbox.due(List.of(), 10)).isEmpty();
  }

  @Test
  void blockedIncidentWaitsUntilUnblocked() {
    IncidentId id = published("Opis", false);
    incidents.block(id, "Dane osobowe w opisie");
    assertThat(outbox.due(List.of(org), 10)).isEmpty();
    incidents.unblock(id);
    assertThat(outbox.due(List.of(org), 10)).hasSize(1);
  }

  @Test
  void sentContentIsNotSentAgainAndEveryChangeRaisesRevision() {
    IncidentId id = published("Opis", false);
    CentralOutbox.Prepared first = prepare().orElseThrow();
    assertThat(first.revision()).isEqualTo(1);
    // Bez potwierdzenia centrali ta sama treść ma ten sam numer.
    assertThat(prepare().orElseThrow().revision()).isEqualTo(1);
    outbox.sent(first);
    assertThat(outbox.due(List.of(org), 10)).isEmpty();

    diagnosis.addEntry(id, TimelineEntryType.NOTE, Instant.now(), "Wpis", user);
    CentralOutbox.Prepared second = prepare().orElseThrow();
    assertThat(second.revision()).isEqualTo(2);
    // Zmiana w trakcie wysyłania nie może zginąć.
    diagnosis.addReference(id, "Źródło", "https://example.test/a");
    outbox.sent(second);
    CentralOutbox.Prepared third = prepare().orElseThrow();
    assertThat(third.revision()).isEqualTo(3);
    assertThat(text(third)).contains("https://example.test/a");
    outbox.refused(third, "HTTP 422");
    assertThat(outbox.due(List.of(org), 10)).isEmpty();
    assertThat(outbox.waiting(1000))
        .anySatisfy(w -> {
          assertThat(w.publicId()).isEqualTo(id.format());
          assertThat(w.attempts()).isEqualTo(1);
          assertThat(w.error()).isEqualTo("HTTP 422");
        });
  }

  @Test
  void hiddenDetailsLookLikeIncidentWithSummaryOnly() {
    IncidentId id = published("TAJNY-OPIS", true);
    diagnosis.addEntry(id, TimelineEntryType.NOTE, Instant.now(), "TAJNY-WPIS", user);
    diagnosis.addIoc(id, IocType.DOMAIN, "tajne.example", null);
    CentralOutbox.Prepared hidden = prepare().orElseThrow();
    assertThat(text(hidden))
        .contains("Podsumowanie", "\"detailsHidden\":false")
        .doesNotContain("TAJNY", "tajne.example", "description", "attachments");
    outbox.sent(hidden);
    // Prace nad ukrytą treścią nie zdradzają się nową rewizją.
    diagnosis.addIoc(id, IocType.DOMAIN, "tajne2.example", null);
    assertThat(outbox.due(List.of(org), 10)).hasSize(1);
    assertThat(prepare()).isEmpty();
    assertThat(outbox.due(List.of(org), 10)).isEmpty();

    IncidentId plain =
        incidents
            .create(
                org,
                "web",
                new IncidentDetails(
                    "Incydent",
                    "Podsumowanie",
                    null,
                    Severity.LOW,
                    null,
                    Instant.now(),
                    null,
                    Set.of()),
                user)
            .getIncidentId();
    incidents.changeStatus(plain, IncidentStatus.PUBLISHED, user);
    assertThat(keys(text(prepare().orElseThrow()))).isEqualTo(keys(text(hidden)));
  }

  @Test
  void unconfirmedLinkStaysInInstance() {
    IncidentId id = report("Opis", false);
    incidents.update(id, details("Opis", Set.of(other)), false, user);
    incidents.changeStatus(id, IncidentStatus.PUBLISHED, user);
    assertThat(text(prepare().orElseThrow())).doesNotContain(other);
    Organization target = organizations.get(other);
    affected.decide(target, affected.of(target).getFirst().getId(), true, user);
    assertThat(text(prepare().orElseThrow())).contains("\"reference\":\"" + other + "\"");
  }

  @Test
  void centralRulingsAreApplied() {
    IncidentId id = report("Opis", false);
    incidents.update(id, details("Opis", Set.of(other)), false, user);
    incidents.changeStatus(id, IncidentStatus.PUBLISHED, user);
    Organization target = organizations.get(other);
    long link = affected.of(target).getFirst().getId();
    affected.decide(target, link, true, user);
    assertThatThrownBy(() -> affected.requestHide(target, link, null))
        .isInstanceOf(ResourceNotFoundException.class);

    rule(id, AffectedRuling.State.CONFIRMED, false, HideRequest.NONE, null);
    assertThatThrownBy(() -> affected.decide(target, link, false, user))
        .isInstanceOf(RuleViolationException.class);
    affected.requestHide(target, link, "Prosimy");
    Instant asked = affected.of(target).getFirst().getHideRequestedAt();
    assertThat(text(prepare().orElseThrow())).contains("Prosimy");
    // Centrala nie zna jeszcze wniosku, więc czeka on dalej.
    rule(id, AffectedRuling.State.CONFIRMED, false, HideRequest.NONE, null);
    assertThat(request(target)).isEqualTo(HideRequest.PENDING);
    rule(id, AffectedRuling.State.CONFIRMED, false, HideRequest.DECLINED, asked);
    assertThat(request(target)).isEqualTo(HideRequest.DECLINED);
    affected.requestHide(target, link, null);
    rule(id, AffectedRuling.State.CONFIRMED, false, HideRequest.DECLINED, asked.minusMillis(1));
    assertThat(request(target)).isEqualTo(HideRequest.PENDING);
    rule(id, AffectedRuling.State.CONFIRMED, true, HideRequest.NONE, Instant.now());
    assertThat(affected.of(target).getFirst().isHidden()).isTrue();
    assertThat(affected.of(target).getFirst().isPublic()).isFalse();
    rule(id, AffectedRuling.State.SEVERED, false, HideRequest.NONE, null);
    assertThat(affected.of(target)).isEmpty();
    // Nieznany incydent i powiązanie są pomijane.
    rule(id, AffectedRuling.State.CONFIRMED, false, HideRequest.NONE, null);
    affected.apply(
        new AffectedRuling(
            "INC-NIEMA-WEB-2026-0001",
            other,
            AffectedRuling.State.SEVERED,
            false,
            HideRequest.NONE,
            null));
    assertThat(affected.of(target)).isEmpty();
  }

  private HideRequest request(Organization target) {
    return affected.of(target).getFirst().getHideRequest();
  }

  private void rule(
      IncidentId id,
      AffectedRuling.State state,
      boolean hidden,
      HideRequest request,
      Instant requestedAt) {
    affected.apply(new AffectedRuling(id.format(), other, state, hidden, request, requestedAt));
  }

  private Optional<CentralOutbox.Prepared> prepare() {
    return outbox.prepare(outbox.due(List.of(org), 10).getFirst());
  }

  private static String text(CentralOutbox.Prepared p) {
    return new String(p.body(), java.nio.charset.StandardCharsets.UTF_8);
  }

  private static List<String> keys(String json) {
    return java.util.regex.Pattern.compile("\"(\\w+)\":")
        .matcher(json)
        .results()
        .map(m -> m.group(1))
        .toList();
  }

  private IncidentId published(String description, boolean hidden) {
    IncidentId id = report(description, hidden);
    incidents.changeStatus(id, IncidentStatus.PUBLISHED, user);
    return id;
  }

  private IncidentId report(String description, boolean hidden) {
    return incidents
        .create(org, "web", details(description, Set.of()), hidden, user)
        .getIncidentId();
  }

  private static IncidentDetails details(String description, Set<String> affected) {
    return new IncidentDetails(
        "Incydent",
        "Podsumowanie",
        description,
        null,
        null,
        null,
        Severity.LOW,
        null,
        Instant.now(),
        null,
        Set.of(),
        affected);
  }
}
