package pl.koder95.incydentariusz.incident;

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
import org.springframework.data.domain.Pageable;
import org.testcontainers.junit.jupiter.Testcontainers;
import pl.koder95.incydentariusz.PostgresTestcontainersConfiguration;
import pl.koder95.incydentariusz.TestData;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.federation.CentralTestConfiguration;
import pl.koder95.incydentariusz.incident.RelatedIncidents.Related;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;
import pl.koder95.incydentariusz.user.Role;

/** Historia zmian, dodatkowe podmioty, szukanie po IoC i powiązane incydenty. */
@SpringBootTest
@Import({PostgresTestcontainersConfiguration.class, CentralTestConfiguration.class})
@Testcontainers(disabledWithoutDocker = true)
class IncidentHistoryIT {

  @Autowired IncidentService incidents;
  @Autowired RevisionService revisions;
  @Autowired RelatedIncidents related;
  @Autowired AffectedService affected;
  @Autowired DiagnosisService diagnosis;
  @Autowired OrganizationService organizations;
  @Autowired AppUserRepository users;

  final Instant now = Instant.now();
  AppUser analyst;
  String org;
  String other;

  @BeforeEach
  void setUp() {
    analyst = TestData.user(users, Role.READER);
    org = organization();
    other = organization();
  }

  @Test
  void everySaveMakesOneRevisionAndUnchangedSaveMakesNone() {
    IncidentId id = create(org, details("Tytuł", "Opis\nwiersz", null, Set.of()));
    Instant created = incidents.get(id).getUpdatedAt();
    // Przeglądarka odsyła CRLF; to nie jest zmiana treści.
    incidents.update(id, details("Tytuł", "Opis\r\nwiersz", null, Set.of()), false, analyst);
    assertThat(latest(id)).hasSize(1);
    assertThat(incidents.get(id).getUpdatedAt()).isEqualTo(created);

    incidents.update(id, details("Nowy", "Inny opis", "sklep", Set.of()), true, analyst);
    incidents.changeStatus(id, IncidentStatus.PUBLISHED, analyst);
    assertThat(latest(id))
        .extracting(RevisionEntry::number, RevisionEntry::kind, RevisionEntry::changed)
        .containsExactly(
            tuple(3, RevisionKind.CHANGED, List.of(RevisionField.STATUS)),
            tuple(
                2,
                RevisionKind.CHANGED,
                List.of(
                    RevisionField.TITLE,
                    RevisionField.PROJECT,
                    RevisionField.DESCRIPTION,
                    RevisionField.VISIBILITY)),
            tuple(1, RevisionKind.CREATED, List.of()));
    assertThat(latest(id)).extracting(RevisionEntry::author).containsOnly(analyst.getDisplayName());

    Revision second = revisions.get(incidents.get(id), 2);
    assertThat(second.previous().title()).isEqualTo("Tytuł");
    assertThat(second.content().title()).isEqualTo("Nowy");
    assertThat(second.content().project().name()).isEqualTo("Sklep");
    assertThat(second.last()).isFalse();
    assertThatThrownBy(() -> revisions.get(incidents.get(id), 4))
        .isInstanceOf(ResourceNotFoundException.class);
  }

  @Test
  void publicHistoryOmitsDraftsHiddenChangesAndVisibility() {
    IncidentId id = create(org, details("Szkic", null, null, Set.of()));
    incidents.update(id, details("Szkic 2", null, null, Set.of()), false, analyst);
    incidents.changeStatus(id, IncidentStatus.PUBLISHED, analyst);
    incidents.update(id, details("Jawna zmiana", null, null, Set.of()), false, analyst);
    incidents.hideDetails(id, true);
    incidents.update(id, details("Ukryta", "Tajne", null, Set.of()), true, analyst);
    incidents.hideDetails(id, false);
    incidents.hideDetails(id, true);
    incidents.update(id, details("Ukryta", "Odsłonięte", null, Set.of()), false, analyst);

    assertThat(revisions.latestPublic(incidents.get(id)))
        .extracting(RevisionEntry::changed)
        .containsExactly(
            List.of(RevisionField.DESCRIPTION),
            List.of(RevisionField.TITLE),
            List.of(RevisionField.STATUS));
    assertThat(revisions.latestPublic(incidents.get(id)))
        .extracting(RevisionEntry::author)
        .containsOnlyNulls();
  }

  @Test
  void additionalPartiesAreStoredWithoutOwnerAndMainProject() {
    IncidentId id =
        create(
            org,
            details(
                "Podmioty",
                null,
                "sklep",
                Set.of(org, org + "/sklep", org + "/api", other, other + "/sklep")));
    assertThat(incidents.get(id).getAffected())
        .extracting(IncidentAffected::getReference)
        .containsExactlyInAnyOrder(org + "/api", other, other + "/sklep");
    incidents.update(
        id, details("Podmioty", null, "sklep", Set.of(other, other + "/api")), false, analyst);
    assertThat(incidents.get(id).getAffected())
        .extracting(IncidentAffected::getReference)
        .containsExactlyInAnyOrder(other, other + "/api");
    assertThat(latest(id).getFirst().changed()).containsExactly(RevisionField.AFFECTED);
    assertThatThrownBy(
            () -> incidents.update(id, details("X", null, null, Set.of("nie-ma")), false, analyst))
        .isInstanceOf(ResourceNotFoundException.class);
    incidents.deleteDraft(id);
    assertThat(incidents.find(id)).isEmpty();
  }

  @Test
  void foreignOrganizationDecidesOnlyAboutVisibleMentions() {
    IncidentId id =
        create(org, details("Wskazanie", null, null, Set.of(other, other + "/api", org + "/api")));
    assertThat(statuses(id))
        .containsExactlyInAnyOrder(
            tuple(org + "/api", AffectedStatus.CONFIRMED),
            tuple(other, AffectedStatus.PENDING),
            tuple(other + "/api", AffectedStatus.PENDING));
    var target = organizations.get(other);
    long mention =
        incidents.get(id).getAffected().stream()
            .filter(a -> a.getReference().equals(other))
            .findFirst()
            .orElseThrow()
            .getId();
    // Szkic i ukryte szczegóły nie zdradzają się prośbą o potwierdzenie.
    assertThat(affected.of(target)).isEmpty();
    assertThatThrownBy(() -> affected.decide(target, mention, true, analyst))
        .isInstanceOf(ResourceNotFoundException.class);
    incidents.changeStatus(id, IncidentStatus.PUBLISHED, analyst);
    incidents.hideDetails(id, true);
    assertThat(affected.pending(target)).isZero();
    assertThatThrownBy(() -> affected.decide(target, mention, true, analyst))
        .isInstanceOf(ResourceNotFoundException.class);
    incidents.hideDetails(id, false);
    assertThat(affected.pending(target)).isEqualTo(2);
    // Organizacja-właściciel nie potwierdza za wskazaną.
    assertThatThrownBy(() -> affected.decide(organizations.get(org), mention, true, analyst))
        .isInstanceOf(ResourceNotFoundException.class);
    assertThat(affected.of(organizations.get(org))).isEmpty();

    affected.decide(target, mention, true, analyst);
    assertThat(affected.pending(target)).isEqualTo(1);
    // Edycja incydentu nie kasuje decyzji.
    incidents.update(
        id, details("Po zmianie", null, null, Set.of(other, other + "/api")), false, analyst);
    assertThat(statuses(id))
        .containsExactlyInAnyOrder(
            tuple(other, AffectedStatus.CONFIRMED), tuple(other + "/api", AffectedStatus.PENDING));
    assertThatThrownBy(() -> affected.decide(target, mention, false, analyst))
        .hasMessageContaining("nie można odrzucić");
    long project = mention(id, other + "/api");
    affected.decide(target, project, false, analyst);
    assertThat(statuses(id)).contains(tuple(other + "/api", AffectedStatus.REJECTED));
    // Ponowne wskazanie po usunięciu znów wymaga potwierdzenia.
    incidents.update(id, details("Po zmianie", null, null, Set.of()), false, analyst);
    incidents.update(id, details("Po zmianie", null, null, Set.of(other)), false, analyst);
    assertThat(statuses(id)).containsExactly(tuple(other, AffectedStatus.PENDING));
    assertThat(revisions.latestPublic(incidents.get(id)))
        .extracting(RevisionEntry::changed)
        .containsExactly(List.of(RevisionField.TITLE), List.of(RevisionField.STATUS));
  }

  @Test
  void centralHidesConfirmsAndSeversLinks() {
    IncidentId id = published(org, details("Centrala", null, null, Set.of(other)));
    var target = organizations.get(other);
    long link = mention(id, other);
    affected.decide(target, link, false, analyst);
    assertThatThrownBy(() -> affected.requestHide(target, link, null))
        .isInstanceOf(RuleViolationException.class);
    // Centrala potwierdza wbrew odrzuceniu i zamyka drogę do ponownego odrzucenia.
    affected.moderate(link, AffectedDecision.CONFIRM, analyst);
    assertThat(isPublic(id)).isTrue();
    assertThatThrownBy(() -> affected.decide(target, link, false, analyst))
        .isInstanceOf(RuleViolationException.class);

    affected.requestHide(target, link, " Trwa postępowanie ");
    assertThat(isPublic(id)).as("sam wniosek nie ukrywa").isTrue();
    assertThatThrownBy(() -> affected.requestHide(target, link, null))
        .isInstanceOf(RuleViolationException.class);
    assertThat(affected.forModeration().getFirst().getHideReason()).isEqualTo("Trwa postępowanie");
    affected.moderate(link, AffectedDecision.DECLINE_HIDE, analyst);
    assertThat(isPublic(id)).isTrue();
    assertThatThrownBy(() -> affected.moderate(link, AffectedDecision.DECLINE_HIDE, analyst))
        .isInstanceOf(RuleViolationException.class);

    IncidentId party = published(other, details("Dotknięta", null, null, Set.of()));
    assertThat(of(party, DetailsScope.PUBLIC)).hasSize(1);
    affected.requestHide(target, link, null);
    affected.moderate(link, AffectedDecision.HIDE, analyst);
    assertThat(isPublic(id)).isFalse();
    assertThat(of(party, DetailsScope.PUBLIC)).isEmpty();
    // Edycja incydentu przez zespół nie odsłania powiązania.
    incidents.update(id, details("Centrala 2", null, null, Set.of(other)), false, analyst);
    assertThat(isPublic(id)).isFalse();
    affected.moderate(link, AffectedDecision.SHOW, analyst);
    assertThat(isPublic(id)).isTrue();

    affected.moderate(link, AffectedDecision.SEVER, analyst);
    assertThat(incidents.get(id).getAffected()).isEmpty();
    assertThat(latest(id).getFirst().changed()).containsExactly(RevisionField.AFFECTED);
    assertThatThrownBy(() -> affected.moderate(link, AffectedDecision.CONFIRM, analyst))
        .isInstanceOf(ResourceNotFoundException.class);
  }

  private boolean isPublic(IncidentId id) {
    return incidents.get(id).getAffected().iterator().next().isPublic();
  }

  private long mention(IncidentId id, String reference) {
    return incidents.get(id).getAffected().stream()
        .filter(a -> a.getReference().equals(reference))
        .findFirst()
        .orElseThrow()
        .getId();
  }

  private List<org.assertj.core.groups.Tuple> statuses(IncidentId id) {
    return incidents.get(id).getAffected().stream()
        .map(a -> tuple(a.getReference(), a.getStatus()))
        .toList();
  }

  private void decide(String organization, boolean confirmed) {
    var target = organizations.get(organization);
    affected.of(target).forEach(a -> affected.decide(target, a.getId(), confirmed, analyst));
  }

  @Test
  void iocSearchFindsHiddenIncidentsOnlyInScope() {
    String host = org + ".example";
    IncidentId open = published(org, details("Jawny", null, null, Set.of()));
    IncidentId hidden = published(org, details("Ukryty", null, null, Set.of()));
    IncidentId draft = create(org, details("Szkic", null, null, Set.of()));
    for (IncidentId id : List.of(open, hidden, draft)) {
      diagnosis.addIoc(id, IocType.DOMAIN, host, null);
    }
    incidents.hideDetails(hidden, true);

    Long own = incidents.get(open).getOwnerOrganization().getId();
    assertThat(byIoc(org + "[.]EXAMPLE", DetailsScope.PUBLIC)).containsExactly(open.format());
    assertThat(byIoc(host, new DetailsScope(false, Set.of(-5L)))).containsExactly(open.format());
    assertThat(byIoc(host, new DetailsScope(false, Set.of(own))))
        .containsExactlyInAnyOrder(open.format(), hidden.format());
    assertThat(byIoc(host, new DetailsScope(true, Set.of())))
        .containsExactlyInAnyOrder(open.format(), hidden.format());
    assertThat(byIoc("inny." + host, DetailsScope.PUBLIC)).isEmpty();
    assertThat(byIoc("x".repeat(1001), DetailsScope.PUBLIC)).isEmpty();
  }

  @Test
  void relatedIncidentsRespectHiddenDetails() {
    IncidentId base = published(org, details("Bazowy", null, "sklep", Set.of(other)));
    IncidentId sameOwner = published(org, details("Ten sam właściciel", null, null, Set.of()));
    IncidentId sameProject = published(org, details("Ten sam projekt", null, "sklep", Set.of()));
    IncidentId party = published(other, details("Dotknięta", null, "api", Set.of()));
    IncidentId ioc = published(organization(), details("Wspólny IoC", null, null, Set.of()));
    IncidentId draft = create(org, details("Szkic", null, "sklep", Set.of()));
    assertThat(of(party, DetailsScope.PUBLIC)).as("bez potwierdzenia").isEmpty();
    decide(other, true);
    diagnosis.addIoc(base, IocType.FILE, org + ".exe", null);
    diagnosis.addIoc(ioc, IocType.FILE, org + ".exe", null);

    assertThat(of(base, DetailsScope.PUBLIC))
        .extracting(Related::publicId)
        .startsWith(ioc.format())
        .containsExactlyInAnyOrder(ioc.format(), sameProject.format(), party.format())
        .doesNotContain(sameOwner.format(), draft.format());
    // Powiązanie działa też z drugiej strony, przez jawnie wskazany podmiot.
    assertThat(of(party, DetailsScope.PUBLIC))
        .extracting(Related::publicId)
        .containsExactly(base.format());

    incidents.hideDetails(ioc, true);
    incidents.hideDetails(base, true);
    Long iocOwner = incidents.get(ioc).getOwnerOrganization().getId();
    assertThat(of(base, DetailsScope.PUBLIC))
        .extracting(Related::publicId)
        .doesNotContain(ioc.format());
    assertThat(of(base, new DetailsScope(false, Set.of(iocOwner))))
        .extracting(Related::publicId)
        .contains(ioc.format());
    assertThat(of(party, DetailsScope.PUBLIC)).isEmpty();
  }

  @Test
  void sharedCategoryRelatesIncidents() {
    IncidentId first = published(org, categorized("rce"));
    IncidentId second = published(other, categorized("rce"));
    assertThat(of(first, DetailsScope.PUBLIC))
        .filteredOn(r -> r.publicId().equals(second.format()))
        .singleElement()
        .satisfies(r -> assertThat(r.sharedCategories()).isEqualTo(1));
  }

  private List<Related> of(IncidentId id, DetailsScope scope) {
    return related.of(incidents.get(id), scope);
  }

  private List<String> byIoc(String ioc, DetailsScope scope) {
    return incidents
        .search(IncidentQuery.builder().ioc(ioc, scope).build(), Pageable.ofSize(20))
        .map(Incident::getPublicId)
        .getContent();
  }

  private List<RevisionEntry> latest(IncidentId id) {
    return revisions.latest(incidents.get(id));
  }

  private IncidentId published(String organization, IncidentDetails details) {
    IncidentId id = create(organization, details);
    incidents.changeStatus(id, IncidentStatus.PUBLISHED, analyst);
    return id;
  }

  private IncidentId create(String organization, IncidentDetails details) {
    return incidents.create(organization, "web", details, analyst).getIncidentId();
  }

  private String organization() {
    String slug = uniqueSlug();
    organizations.create(slug, "Organizacja " + slug, analyst);
    organizations.createGroup(slug, "web", "Aplikacje webowe", null);
    organizations.createProject(slug, "sklep", "Sklep", null);
    organizations.createProject(slug, "api", "API", null);
    return slug;
  }

  private IncidentDetails categorized(String category) {
    // Przyszła data wykrycia stawia incydent testu przed innymi o tej samej sile powiązania.
    return new IncidentDetails(
        "Kategoria",
        null,
        null,
        Severity.LOW,
        null,
        now.plusSeconds(86_400),
        null,
        Set.of(category));
  }

  private IncidentDetails details(
      String title, String description, String project, Set<String> affected) {
    return new IncidentDetails(
        title,
        null,
        description,
        null,
        null,
        null,
        Severity.HIGH,
        project,
        now,
        null,
        Set.of(),
        affected);
  }
}
