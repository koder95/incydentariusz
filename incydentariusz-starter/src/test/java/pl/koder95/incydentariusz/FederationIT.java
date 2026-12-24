package pl.koder95.incydentariusz;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import pl.koder95.incydentariusz.federation.CentralLink;
import pl.koder95.incydentariusz.federation.CentralOutbox;
import pl.koder95.incydentariusz.federation.CentralRootKey;
import pl.koder95.incydentariusz.federation.CentralSync;
import pl.koder95.incydentariusz.federation.IncidentMessage;
import pl.koder95.incydentariusz.federation.IncidentReception;
import pl.koder95.incydentariusz.federation.IncidentRequests;
import pl.koder95.incydentariusz.federation.InformantService;
import pl.koder95.incydentariusz.federation.RequestState;
import pl.koder95.incydentariusz.federation.RequestedIncidents;
import pl.koder95.incydentariusz.incident.AffectedDecision;
import pl.koder95.incydentariusz.incident.AffectedService;
import pl.koder95.incydentariusz.incident.DiagnosisService;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentDetails;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.incident.IocType;
import pl.koder95.incydentariusz.incident.LeakedData;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.incident.TimelineEntryType;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;
import pl.koder95.incydentariusz.user.Role;

/** Dwie prawdziwe instancje: centrala i informator z własną bazą, połączone przez HTTP. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(CentralTestConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class FederationIT {

  @Container @ServiceConnection
  static PostgreSQLContainer postgres =
      new PostgreSQLContainer("postgres:17-alpine")
          .withEnv("POSTGRES_INITDB_ARGS", "--no-sync")
          .withTmpFs(java.util.Map.of("/var/lib/postgresql/data", "rw"))
          .withCommand("postgres", "-c", "fsync=off", "-c", "full_page_writes=off")
          .withStartupTimeout(java.time.Duration.ofMinutes(3));

  @TempDir static Path files;

  @LocalServerPort int port;
  @Autowired InformantService informants;
  @Autowired IncidentReception reception;
  @Autowired IncidentRequests requests;
  @Autowired OrganizationService organizations;
  @Autowired IncidentService incidents;
  @Autowired DiagnosisService diagnosis;
  @Autowired AffectedService affected;
  @Autowired AppUserRepository users;
  @Autowired JdbcClient jdbc;

  ConfigurableApplicationContext remote;
  String code;
  String token;
  AppUser central;
  AppUser local;

  @BeforeAll
  void start() {
    central = users.save(new AppUser("c@example.test", "Centrala", Role.ADMIN, Instant.now()));
    organizations.create("oper", "Operator", central);
    organizations.createInformantGroup("oper");
    organizations.create("gmina", "Gmina", central);
    organizations.create("obca", "Obca", central);
    InformantService.Issued issued =
        informants.register(organizations.get("oper"), "Inf", "https://inf.example", null);
    code = issued.informant().getCode();
    token = issued.token();
    informants.activate(code);
    informants.assign(code, "gmina");

    jdbc.sql("create database informator").update();
    remote = informant("http://localhost:" + port, token, "informator", true);
    AppUserRepository remoteUsers = remote.getBean(AppUserRepository.class);
    local = remoteUsers.save(new AppUser("i@example.test", "Lokalna", Role.READER, Instant.now()));
    OrganizationService there = remote.getBean(OrganizationService.class);
    for (String slug : List.of("gmina", "obca", "inna")) {
      there.create(slug, slug, local);
      there.createGroup(slug, "web", "Strony", null);
    }
    there.createProject("gmina", "portal", "Portal", null);
  }

  @AfterAll
  void stop() {
    if (remote != null) {
      remote.close();
    }
  }

  @Test
  void incidentReachesCentralWithItsNumberAndDetails() throws Exception {
    DiagnosisService there = remote.getBean(DiagnosisService.class);
    IncidentId id = published("gmina", "Opis **publiczny**", false, Set.of());
    there.addIoc(id, IocType.DOMAIN, "zly.example", null);
    there.addEntry(
        id,
        TimelineEntryType.NOTE,
        Instant.parse("2026-01-07T11:00:00Z"),
        true,
        "Bez godziny",
        local);
    IncidentId hidden = published("gmina", "TAJNE", true, Set.of());
    IncidentId foreign = published("inna", "Nieprzypisana", false, Set.of());
    IncidentId draft = draft("gmina", "SZKIC", false, Set.of());

    assertThat(sync()).isTrue();
    Incident received = incidents.get(id);
    assertThat(received.getDescriptionMd()).isEqualTo("Opis **publiczny**");
    assertThat(received.getProject().getName()).isEqualTo("Portal");
    assertThat(received.getGroup().getName()).isEqualTo("Strony");
    assertThat(diagnosis.of(received).iocs()).hasSize(1);
    assertThat(diagnosis.of(received).timeline())
        .singleElement()
        .satisfies(e -> assertThat(e.isDateOnly()).isTrue());
    assertThat(incidents.get(hidden).getDescriptionMd()).isNull();
    assertThat(incidents.get(hidden).isDetailsHidden()).isFalse();
    assertThat(incidents.find(foreign)).isEmpty();
    assertThat(incidents.find(draft)).isEmpty();
    assertThat(waiting()).contains(foreign.format()).doesNotContain(id.format(), hidden.format());
    CentralLink.State state = remote.getBean(CentralLink.class).state();
    assertThat(state.informant()).isEqualTo(code);
    assertThat(state.error()).isNull();
    assertThat(informants.get(code).getLastSyncAt()).isNotNull();

    remote
        .getBean(IncidentService.class)
        .update(id, details("Opis zmieniony", Set.of()), true, local);
    assertThat(sync()).isTrue();
    assertThat(incidents.get(id).getDescriptionMd()).isNull();
    assertThat(diagnosis.of(incidents.get(id)).iocs()).isEmpty();
    // Gość nie dowiaduje się o informatorze ani o załącznikach (R-ROLE-6, R-FED-9).
    jdbc.sql("update received_incident set has_attachments = true").update();
    assertThat(reception.source(incidents.get(id)))
        .hasValueSatisfying(source -> assertThat(source.attachments()).isTrue());
    assertThat(get("/incidents/" + id.format()).body())
        .contains("Incydent testowy")
        .doesNotContain(code, "prowadzi inna instancja", "inf.example");
  }

  @Test
  void centralRulingsReachInformant() {
    AffectedService there = remote.getBean(AffectedService.class);
    var remoteTarget = remote.getBean(OrganizationService.class).get("obca");
    IncidentId id = published("gmina", "Powiązany", false, Set.of("obca"));
    long link = there.of(remoteTarget).getFirst().getId();
    sync();
    assertThat(affected.of(organizations.get("obca"))).isEmpty();
    there.decide(remoteTarget, link, true, local);
    sync();
    long moderated = affected.of(organizations.get("obca")).getFirst().getId();
    affected.moderate(moderated, AffectedDecision.CONFIRM, central);
    sync();
    assertThat(there.canWithdraw(there.of(remoteTarget).getFirst())).isFalse();
    there.requestHide(remoteTarget, link, "Powód");
    sync();
    assertThat(affected.of(organizations.get("obca")).getFirst().getHideReason())
        .isEqualTo("Powód");
    affected.moderate(moderated, AffectedDecision.HIDE, central);
    sync();
    assertThat(there.of(remoteTarget).getFirst().isHidden()).isTrue();
    sync();
    assertThat(affected.of(organizations.get("obca")).getFirst().isHidden()).isTrue();
    affected.moderate(moderated, AffectedDecision.SEVER, central);
    sync();
    assertThat(there.of(remoteTarget)).isEmpty();
    sync();
    assertThat(affected.of(organizations.get("obca"))).isEmpty();
    assertThat(reception.sync(informants.get(code)).rulings())
        .noneMatch(r -> r.incident().equals(id.format()));
  }

  @Test
  void onlyActiveInformantWithTokenIsServedAndResponsesAreSigned() throws Exception {
    String nonce = "a".repeat(32);
    HttpResponse<String> hello = federation("/hello", nonce, null);
    assertThat(hello.statusCode()).isEqualTo(200);
    assertThat(hello.headers().firstValue("Incydentariusz-Signature")).isPresent();
    assertThat(hello.headers().firstValue("Set-Cookie")).isEmpty();
    assertThat(federation("/hello", "krótka", null).statusCode()).isEqualTo(400);
    assertThat(post("/sync", nonce, null).statusCode()).isEqualTo(401);
    assertThat(post("/sync", nonce, "inf_" + "a".repeat(43)).statusCode()).isEqualTo(401);
    HttpResponse<String> served = post("/sync", nonce, token);
    assertThat(served.statusCode()).isEqualTo(200);
    assertThat(served.body()).contains(code, "gmina").doesNotContain("obca\",");
    informants.suspend(code);
    try {
      assertThat(post("/sync", nonce, token).statusCode()).isEqualTo(401);
      assertThat(sync()).isFalse();
      assertThat(remote.getBean(CentralLink.class).state().error()).contains("token");
    } finally {
      informants.activate(code);
    }
    assertThat(sync()).isTrue();
    // U informatora tego API nie ma.
    int remotePort =
        remote.getEnvironment().getRequiredProperty("local.server.port", Integer.class);
    assertThat(
            http.send(
                    HttpRequest.newBuilder(
                            URI.create(
                                "http://localhost:" + remotePort + "/api/federation/v1/hello"))
                        .header("Incydentariusz-Nonce", nonce)
                        .build(),
                    HttpResponse.BodyHandlers.ofString())
                .statusCode())
        .isEqualTo(404);
  }

  @Test
  void foreignIncidentsAreShownLiveAndNeverStored() throws Exception {
    organizations.createGroup("obca", "web", "Portal obcej", null);
    IncidentId open = local("Zeppelin jawny", "Opis **ważny** <script>alert(1)</script>", false);
    IncidentId hidden = local("Zeppelin drugi", "TAJNE-LOKALNE", true);
    IncidentId draft =
        incidents
            .create("obca", "web", foreignDetails("Zeppelin szkic", "SZKIC"), false, central)
            .getIncidentId();
    diagnosis.addIoc(open, IocType.DOMAIN, "obcy.example", null);
    diagnosis.addIoc(hidden, IocType.DOMAIN, "tajny.example", null);
    // Drugi informator udostępnił centrali ukryte szczegóły; dalej nie mogą wyjść.
    organizations.create("trzecia", "Trzecia", central);
    String other =
        informants
            .register(organizations.get("oper"), "Drugi", "https://drugi.example", null)
            .informant()
            .getCode();
    informants.activate(other);
    informants.assign(other, "trzecia");
    IncidentId shared = new IncidentId("trzecia", "web", 2026, 1);
    Instant now = Instant.now();
    reception.receive(
        informants.get(other),
        shared,
        new IncidentMessage(
            1,
            "trzecia",
            new IncidentMessage.Named("web", "Strony"),
            null,
            "Zeppelin udostępniony",
            "Podsumowanie",
            Severity.HIGH,
            IncidentStatus.PUBLISHED,
            now,
            null,
            true,
            null,
            now,
            null,
            now,
            List.of(),
            true,
            "TAJNE-UDOSTĘPNIONE",
            null,
            null,
            null,
            List.of(LeakedData.HEALTH),
            "TAJNE-DANE",
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            null,
            true));
    IncidentId own = published("gmina", "Zeppelin własny", false, Set.of());
    sync();

    List<String> before = rows();
    String list = there("/incidents/central?q=zeppelin").body();
    assertThat(list)
        .contains(open.format(), hidden.format(), shared.format(), "Znaleziono: 3")
        .doesNotContain(draft.format(), own.format(), "INF-", "prowadzi centrala");
    assertThat(there("/incidents/central?q=TAJNE").body()).contains("Znaleziono: 0");
    assertThat(there("/incidents/central?ioc=tajny.example").body()).contains("Znaleziono: 0");
    assertThat(there("/incidents/central?ioc=obcy[.]example").body()).contains("Znaleziono: 1");
    assertThat(there("/incidents/central?ioc=obcy.example&org=obca").body())
        .contains(open.format(), "Znaleziono: 1");
    assertThat(there("/incidents/central?severity=ZLA").body())
        .contains("Filtr severity przyjmuje")
        .doesNotContain("Centrala nie odpowiada");

    HttpResponse<String> detail = there("/incidents/central/" + open.format());
    assertThat(detail.statusCode()).isEqualTo(200);
    assertThat(detail.body())
        .contains("<strong>ważny</strong>", "obcy.example", "/incidents/" + open.format())
        .doesNotContain("<script>alert", "INF-");
    for (IncidentId id : List.of(hidden, shared)) {
      assertThat(there("/incidents/central/" + id.format()).body())
          .contains("Podsumowanie")
          .doesNotContain("TAJNE", "tajny.example", "ukryt", "Załącznik", other);
    }
    for (IncidentId id : List.of(draft, own, new IncidentId("obca", "web", 2020, 9))) {
      assertThat(there("/incidents/central/" + id.format()).statusCode()).isEqualTo(404);
    }
    assertThat(rows()).isEqualTo(before);

    // Bez centrali własne incydenty działają, a w miejscu cudzych jest komunikat.
    informants.suspend(code);
    try {
      HttpResponse<String> down = there("/incidents/central");
      assertThat(down.statusCode()).isEqualTo(200);
      assertThat(down.body()).contains("Centrala nie odpowiada").doesNotContain("token");
      assertThat(there("/incidents/central/" + open.format()).statusCode()).isEqualTo(503);
      assertThat(there("/incidents").body()).contains(own.format(), "Inne instancje");
    } finally {
      informants.activate(code);
    }
  }

  /**
   * Informator ma adres, z którym centrala nie może się połączyć; wystarcza jego synchronizacja.
   */
  @Test
  void requestFromCentralBecomesDraftOnceWithInformantNumber() throws Exception {
    organizations.create("dalej", "Dalej", central);
    informants.assign(code, "dalej");
    OrganizationService there = remote.getBean(OrganizationService.class);
    there.create("dalej", "Dalej", local);
    there.createGroup("dalej", "web", "Strony", null);
    there.createGroup("dalej", "ops", "Infrastruktura", null);
    organizations.createProject("dalej", "tylkotu", "Tylko w centrali", null);

    String nonce = "b".repeat(32);
    assertThat(pendingHeader(nonce)).isEqualTo("0");
    UUID first = requests.submit("dalej", "", requested("tylkotu"), true, central, null);
    assertThat(pendingHeader(nonce)).isEqualTo("1");
    assertThat(sync()).isTrue();
    // Informator ma dwie grupy, więc odmawia i podaje, z których wybrać.
    assertThat(requests.find(first).orElseThrow())
        .satisfies(r -> assertThat(r.state()).isEqualTo(RequestState.REFUSED))
        .satisfies(r -> assertThat(r.note()).contains("OPS, WEB"));

    UUID second = requests.submit("dalej", "web", requested("tylkotu"), true, central, first);
    String content =
        jdbc.sql("select content from incident_request where id = ?")
            .param(second)
            .query(String.class)
            .single();
    assertThat(sync()).isTrue();
    IncidentRequests.Entry accepted = requests.find(second).orElseThrow();
    assertThat(accepted.state()).isEqualTo(RequestState.ACCEPTED);
    assertThat(accepted.publicId()).matches("INC-DALEJ-WEB-\\d{4}-0001");
    assertThat(accepted.note()).contains("projekt tylkotu").doesNotContain("phishing");
    IncidentId id = IncidentId.parse(accepted.publicId());
    IncidentService remoteIncidents = remote.getBean(IncidentService.class);
    Incident draft = remoteIncidents.get(id);
    assertThat(draft.getStatus()).isEqualTo(IncidentStatus.DRAFT);
    assertThat(draft.isDetailsHidden()).isTrue();
    assertThat(draft.getAuthor()).isNull();
    assertThat(draft.isDetectedDateOnly()).isTrue();
    assertThat(draft.getTitle()).isEqualTo("Zgłoszony w centrali");
    assertThat(remote.getBean(RequestedIncidents.class).isRequested(draft)).isTrue();
    assertThat(incidents.find(id)).isEmpty();

    // Zgubiona odpowiedź: centrala nadal czeka i poda to samo żądanie jeszcze raz.
    jdbc.sql(
            """
            update incident_request set state = 'WAITING', public_id = null, title = 'x',
              content = ? where id = ?
            """)
        .param(content)
        .param(second)
        .update();
    List<String> before = rows();
    assertThat(sync()).isTrue();
    assertThat(requests.find(second).orElseThrow().publicId()).isEqualTo(id.format());
    assertThat(rows()).isEqualTo(before);

    // Po publikacji wraca zwykłą synchronizacją, bez ukrytych szczegółów.
    remoteIncidents.changeStatus(id, IncidentStatus.PUBLISHED, local);
    assertThat(sync()).isTrue();
    assertThat(incidents.get(id).isReceived()).isTrue();
    assertThat(incidents.get(id).isDetectedDateOnly()).isTrue();
    assertThat(get("/incidents/" + id.format()).body())
        .contains("Wykryto 07.01.2026")
        .doesNotContain("07.01.2026 12:00");
    assertThat(incidents.get(id).getDescriptionMd()).isNull();
    assertThat(requests.find(second).orElseThrow().known()).isTrue();

    assertThat(federation("/requests", nonce, null).statusCode()).isEqualTo(401);
    assertThat(post("/requests/" + second, nonce, token).statusCode()).isEqualTo(400);
    assertThat(there("/incidents/requests").statusCode()).isIn(302, 404);
  }

  /** Scenariusz 7 z sekcji 16 wymagań, od wysłania po odrzucenie obcej centrali. */
  @Test
  void acceptanceScenarioSeven() throws Exception {
    IncidentId hidden = published("gmina", "UKRYTE-U-INFORMATORA", true, Set.of());
    organizations.create("scen", "Scenariusz", central);
    informants.assign(code, "scen");
    OrganizationService there = remote.getBean(OrganizationService.class);
    there.create("scen", "Scenariusz", local);
    there.createGroup("scen", "web", "Strony", null);
    assertThat(sync()).isTrue();

    // Ten sam identyfikator w centrali, a ukrytej treści nie ma nigdzie w jej bazie.
    HttpResponse<String> page = get("/incidents/" + hidden.format());
    assertThat(page.statusCode()).isEqualTo(200);
    assertThat(page.body()).contains(hidden.format()).doesNotContain("UKRYTE-U-INFORMATORA");
    assertThat(
            jdbc.sql(
                    """
                    select count(*) from incident i
                    left join incident_revision r on r.incident_id = i.id
                    where i.description_md like '%UKRYTE-U%' or r.snapshot like '%UKRYTE-U%'
                    """)
                .query(Integer.class)
                .single())
        .isZero();

    UUID request = requests.submit("scen", "", requested(null), false, central, null);
    assertThat(sync()).isTrue();
    String number = requests.find(request).orElseThrow().publicId();
    assertThat(number).startsWith("INC-SCEN-WEB-").endsWith("-0001");
    remote
        .getBean(IncidentService.class)
        .changeStatus(IncidentId.parse(number), IncidentStatus.PUBLISHED, local);
    assertThat(sync()).isTrue();
    assertThat(get("/incidents/" + number).body()).contains("Zgłoszony w centrali");

    // Zwykły informator ufa tylko kluczowi właściciela, więc testowa centrala jest dla niego obca.
    InformantService.Issued issued =
        informants.register(
            organizations.get("oper"), "Ostrożny", "https://ostrozny.example", null);
    String careful = issued.informant().getCode();
    informants.activate(careful);
    jdbc.sql("create database ostrozny").update();
    try (ConfigurableApplicationContext instance =
        informant("http://localhost:" + port, issued.token(), "ostrozny", false)) {
      AppUser someone =
          instance
              .getBean(AppUserRepository.class)
              .save(new AppUser("o@example.test", "Ostrożna", Role.READER, Instant.now()));
      instance.getBean(OrganizationService.class).create("ostr", "Ostrożna", someone);
      instance.getBean(OrganizationService.class).createGroup("ostr", "web", "Strony", null);
      IncidentService own = instance.getBean(IncidentService.class);
      IncidentId kept = own.create("ostr", "web", requested(null), false, someone).getIncidentId();
      own.changeStatus(kept, IncidentStatus.PUBLISHED, someone);
      assertThat(instance.getBean(CentralSync.class).run()).isFalse();
      CentralLink.State state = instance.getBean(CentralLink.class).state();
      assertThat(state.successAt()).isNull();
      assertThat(state.error()).contains("nie podpisał klucz główny");
      assertThat(instance.getBean(CentralOutbox.class).countWaiting()).isEqualTo(1);
      assertThat(incidents.find(kept)).isEmpty();
    }
    // Token nie wyszedł, bo centrala nie przeszła sprawdzenia.
    assertThat(informants.get(careful).getLastSyncAt()).isNull();
  }

  private String pendingHeader(String nonce) throws Exception {
    return post("/sync", nonce, token)
        .headers()
        .firstValue("Incydentariusz-Pending-Requests")
        .orElse(null);
  }

  private static IncidentDetails requested(String project) {
    return new IncidentDetails(
        "Zgłoszony w centrali",
        "Podsumowanie",
        "Opis ze zgłoszenia",
        null,
        null,
        null,
        Severity.MEDIUM,
        project,
        Instant.parse("2026-01-07T11:00:00Z"),
        null,
        Set.of("phishing"),
        Set.of(),
        Set.of(),
        null,
        true,
        false);
  }

  private IncidentId local(String title, String description, boolean hidden) {
    IncidentId id =
        incidents
            .create("obca", "web", foreignDetails(title, description), hidden, central)
            .getIncidentId();
    incidents.changeStatus(id, IncidentStatus.PUBLISHED, central);
    return id;
  }

  private static IncidentDetails foreignDetails(String title, String description) {
    return new IncidentDetails(
        title, "Podsumowanie", description, Severity.LOW, null, Instant.now(), null, Set.of());
  }

  /** Liczba wierszy każdej tabeli informatora. */
  private List<String> rows() {
    return remote
        .getBean(JdbcClient.class)
        .sql(
            """
            select table_name || '=' || (xpath('/row/c/text()', query_to_xml(
              format('select count(*) as c from %I', table_name), false, true, '')))[1]::text
            from information_schema.tables
            where table_schema = 'public' and table_type = 'BASE TABLE' order by 1
            """)
        .query(String.class)
        .list();
  }

  private HttpResponse<String> there(String path) throws Exception {
    int remotePort =
        remote.getEnvironment().getRequiredProperty("local.server.port", Integer.class);
    return http.send(
        HttpRequest.newBuilder(
                URI.create(
                    "http://localhost:"
                        + remotePort
                        + path.replace("[", "%5B").replace("]", "%5D")))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private final HttpClient http = HttpClient.newHttpClient();

  private HttpResponse<String> get(String path) throws Exception {
    return http.send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> federation(String path, String nonce, String bearer)
      throws Exception {
    return http.send(request(path, nonce, bearer).build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> post(String path, String nonce, String bearer) throws Exception {
    return http.send(
        request(path, nonce, bearer).POST(HttpRequest.BodyPublishers.noBody()).build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private HttpRequest.Builder request(String path, String nonce, String bearer) {
    HttpRequest.Builder builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/federation/v1" + path))
            .header("Incydentariusz-Nonce", nonce.replace("ó", "o"));
    return bearer == null ? builder : builder.header("Authorization", "Bearer " + bearer);
  }

  private boolean sync() {
    return remote.getBean(CentralSync.class).run();
  }

  private List<String> waiting() {
    return remote.getBean(CentralOutbox.class).waiting(100).stream()
        .map(CentralOutbox.Waiting::publicId)
        .toList();
  }

  private IncidentId published(
      String org, String description, boolean hidden, Set<String> affected) {
    IncidentId id = draft(org, description, hidden, affected);
    remote.getBean(IncidentService.class).changeStatus(id, IncidentStatus.PUBLISHED, local);
    return id;
  }

  private IncidentId draft(String org, String description, boolean hidden, Set<String> affected) {
    IncidentDetails details = details(description, affected);
    if (!"gmina".equals(org)) {
      details =
          new IncidentDetails(
              "Inny", null, description, Severity.LOW, null, Instant.now(), null, Set.of());
    }
    return remote
        .getBean(IncidentService.class)
        .create(org, "web", details, hidden, local)
        .getIncidentId();
  }

  private static IncidentDetails details(String description, Set<String> affected) {
    return new IncidentDetails(
        "Incydent testowy",
        "Podsumowanie",
        description,
        null,
        null,
        null,
        Severity.LOW,
        "portal",
        Instant.now(),
        null,
        Set.of("phishing"),
        affected);
  }

  private static ConfigurableApplicationContext informant(
      String central, String token, String database, boolean testRootKey) {
    return new SpringApplicationBuilder(IncydentariuszApplication.class)
        // Bez klucza testowego informator ufa tylko kluczowi właściciela i odrzuca testową
        // centralę.
        .initializers(context -> {
          if (testRootKey) {
            ((GenericApplicationContext) context)
                .registerBean(
                    "testRootKey",
                    CentralRootKey.class,
                    CentralTestConfiguration::rootKey,
                    definition -> definition.setPrimary(true));
          }
        })
        .run(
            "--server.port=0",
            "--spring.jmx.enabled=false",
            "--spring.datasource.url="
                + postgres.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1"),
            "--spring.datasource.username=" + postgres.getUsername(),
            "--spring.datasource.password=" + postgres.getPassword(),
            "--incydentariusz.mode=INFORMANT",
            "--incydentariusz.attachments.dir=" + files,
            "--incydentariusz.sync.interval=PT12H",
            "--incydentariusz.sync.central-url=" + central,
            "--incydentariusz.sync.token=" + token);
  }
}
