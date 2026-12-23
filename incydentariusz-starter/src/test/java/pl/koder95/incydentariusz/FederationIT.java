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
import pl.koder95.incydentariusz.federation.IncidentReception;
import pl.koder95.incydentariusz.federation.InformantService;
import pl.koder95.incydentariusz.incident.AffectedDecision;
import pl.koder95.incydentariusz.incident.AffectedService;
import pl.koder95.incydentariusz.incident.DiagnosisService;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentDetails;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.incident.IocType;
import pl.koder95.incydentariusz.incident.Severity;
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
    remote = informant("http://localhost:" + port, token);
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
    IncidentId hidden = published("gmina", "TAJNE", true, Set.of());
    IncidentId foreign = published("inna", "Nieprzypisana", false, Set.of());
    IncidentId draft = draft("gmina", "SZKIC", false, Set.of());

    assertThat(sync()).isTrue();
    Incident received = incidents.get(id);
    assertThat(received.getDescriptionMd()).isEqualTo("Opis **publiczny**");
    assertThat(received.getProject().getName()).isEqualTo("Portal");
    assertThat(received.getGroup().getName()).isEqualTo("Strony");
    assertThat(diagnosis.of(received).iocs()).hasSize(1);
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

  private static ConfigurableApplicationContext informant(String central, String token) {
    return new SpringApplicationBuilder(IncydentariuszApplication.class)
        // Bez tego informator ufałby tylko kluczowi właściciela i odrzucił testową centralę.
        .initializers(context ->
            ((GenericApplicationContext) context)
                .registerBean(
                    "testRootKey",
                    CentralRootKey.class,
                    CentralTestConfiguration::rootKey,
                    definition -> definition.setPrimary(true)))
        .run(
            "--server.port=0",
            "--spring.jmx.enabled=false",
            "--spring.datasource.url="
                + postgres.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/informator$1"),
            "--spring.datasource.username=" + postgres.getUsername(),
            "--spring.datasource.password=" + postgres.getPassword(),
            "--incydentariusz.mode=INFORMANT",
            "--incydentariusz.attachments.dir=" + files,
            "--incydentariusz.sync.interval=PT12H",
            "--incydentariusz.sync.central-url=" + central,
            "--incydentariusz.sync.token=" + token);
  }
}
