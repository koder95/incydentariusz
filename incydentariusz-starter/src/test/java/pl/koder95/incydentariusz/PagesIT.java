package pl.koder95.incydentariusz;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.security.core.authority.FactorGrantedAuthority.PASSWORD_AUTHORITY;
import static org.springframework.security.core.authority.FactorGrantedAuthority.WEBAUTHN_AUTHORITY;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.FactorGrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import pl.koder95.incydentariusz.common.LegalProperties;
import pl.koder95.incydentariusz.federation.InformantService;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentDetails;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.notification.NotificationRepository;
import pl.koder95.incydentariusz.organization.MemberRole;
import pl.koder95.incydentariusz.organization.MembershipService;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.subscription.SubscriptionRepository;
import pl.koder95.incydentariusz.subscription.SubscriptionService;
import pl.koder95.incydentariusz.subscription.SubscriptionTarget;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;
import pl.koder95.incydentariusz.user.Role;
import pl.koder95.incydentariusz.user.TestTotp;
import pl.koder95.incydentariusz.vulnerability.RemediationService;
import pl.koder95.incydentariusz.vulnerability.RemediationStatus;

/**
 * Renderuje strony na prawdziwej bazie z danymi demonstracyjnymi i sprawdza formularze. Kompilator
 * Mustache zgłasza brakujące klucze, więc test wyłapuje też literówki w szablonach.
 */
@SpringBootTest(
    properties = {
      "incydentariusz.demo-data=true",
      "incydentariusz.main-informant-email=informator@example.test",
      "incydentariusz.admin-password=haslo-testowe-1",
      "incydentariusz.scheduling.enabled=false",
      "incydentariusz.catalog.online=false",
      "incydentariusz.legal.operator=Osoba <testowa>",
      "incydentariusz.legal.email=kontakt@operator.test"
    })
@AutoConfigureMockMvc
@Import({PagesIT.Postgres.class, CentralTestConfiguration.class})
@Testcontainers(disabledWithoutDocker = true)
class PagesIT {

  static final String YEAR = String.valueOf(Year.now().getValue());
  static final String LOG4SHELL = "INC-ACME-WEB-" + YEAR + "-0042";
  static final String PHISHING = "INC-OR1-OPS-" + YEAR + "-0003";
  static final String DRAFT = "INC-ACME-WEB-" + YEAR + "-0043";
  static final String XZ = "INC-KDR-SEC-" + YEAR + "-0007";

  /** Konta z danych demonstracyjnych (hasło {@link #DEMO_PASSWORD}). */
  static final String ANALYST = "analityk@incydentariusz.local";

  static final String REPORTER = "zglaszajacy@incydentariusz.local";
  static final String MANAGER = "zarzadca@incydentariusz.local";
  static final String ADMIN = "informator@example.test";
  static final String DEMO_PASSWORD = "demo-haslo-dev";

  @Autowired JdbcTemplate jdbcTemplate;
  @Autowired MockMvcTester mvc;

  @MockitoBean JavaMailSender mailSender;

  @Autowired IncidentService incidentService;
  @Autowired AppUserRepository users;
  @Autowired SubscriptionRepository subscriptionRepository;
  @Autowired NotificationRepository notificationRepository;
  @Autowired SubscriptionService subscriptionService;
  @Autowired OrganizationService organizationService;
  @Autowired MembershipService membershipService;
  @Autowired RemediationService remediationService;
  @Autowired InformantService informantService;
  @Autowired PasswordEncoder encoder;

  static Stream<String> publicPages() {
    return Stream.of(
        "/",
        "/incidents",
        "/incidents?severity=HIGH&status=RESOLVED",
        "/incidents?org=acme&q=sesji",
        "/incidents?q=nic-takiego",
        "/incidents?severity=bzdura&status=DRAFT",
        "/incidents/" + LOG4SHELL,
        "/incidents/" + LOG4SHELL + "/vulnerabilities",
        "/incidents/" + LOG4SHELL + "/remediation",
        "/incidents/" + PHISHING,
        "/incidents/" + PHISHING.toLowerCase(),
        "/orgs",
        "/orgs/acme",
        "/orgs/kdr/groups",
        "/orgs/acme/groups/web",
        "/orgs/acme/groups/old",
        "/projects/acme/shop",
        "/projects/or1/portal",
        "/cve",
        "/cve/CVE-2021-44228",
        "/cwe",
        "/cwe/CWE-502",
        "/cwe/CWE-79",
        "/cwe?q=injection",
        "/cwe?q=79&page=3",
        "/incidents?org=acme&group=web&project=shop&category=rce&from=2026-01-01&to=2026-12-31",
        "/incidents?group=web&from=bzdura&page=-1",
        "/incidents?page=2147483647",
        "/taxonomy",
        "/login",
        "/login?error",
        "/register",
        "/password/forgot",
        "/privacy",
        "/terms",
        "/contact",
        "/accessibility",
        "/report",
        "/report?address=/orgs/acme",
        "/account-deleted");
  }

  @ParameterizedTest
  @MethodSource("publicPages")
  void publicPagesRenderForAnonymous(String url) {
    assertThat(mvc.get().uri(url))
        .hasStatusOk()
        .bodyText()
        .contains("</html>", "/css/app.css", "Załóż konto")
        .doesNotContain("{{", "href=\"/informants");
  }

  @Test
  void incidentPageShowsDataFromDatabase() {
    assertThat(mvc.get().uri("/incidents/" + LOG4SHELL))
        .hasStatusOk()
        .bodyText()
        .contains(
            "Zdalne wykonanie kodu w sklepie",
            "Złagodzony",
            "Sklep internetowy",
            "<h3>Przebieg</h3>",
            "Nieaktualna zależność");
  }

  @Test
  void fullTextSearchFindsIncidents() {
    assertThat(mvc.get().uri("/incidents?q=sesji"))
        .hasStatusOk()
        .bodyText()
        .contains("Wyciek sesji z bramy VPN")
        .doesNotContain("Phishing z podszyciem");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/incidents/INC-XXX-YYY-2026-0001",
        "/incidents/nie-id",
        "/orgs/brak",
        "/cve/CVE-1999-0001",
        "/cve/CVE-2024-3094",
        "/cve/CWE-79",
        "/cwe/CWE-999999",
        "/cwe/xss"
      })
  void unknownResourcesAre404(String url) {
    assertThat(mvc.get().uri(url)).hasStatus(404);
  }

  @Test
  void publishedRemediationIsPublicButWorkInProgressIsNot() {
    assertThat(mvc.get().uri("/incidents/" + LOG4SHELL + "/vulnerabilities"))
        .bodyText()
        .contains("CVE-2021-44228", "2.17.1", "Usunięte", "CWE-917", "Ryzyko zaakceptowane")
        .doesNotContain("Podepnij CVE / CWE", "Zmień stan");
    assertThat(mvc.get().uri("/incidents/" + LOG4SHELL + "/remediation"))
        .bodyText()
        .contains("Opublikowano", "Podatna biblioteka logowania")
        .doesNotContain("Opublikuj", "Zapisz podsumowanie", "Szkic raportu");
    assertThat(mvc.get().uri("/incidents/" + LOG4SHELL)).bodyText().contains("<dt>CVSS</dt>");

    // Bez opublikowanego raportu zakładki CVE/CWE i raportu nie mają treści: nie ma ich wcale.
    assertThat(mvc.get().uri("/incidents/" + XZ + "/vulnerabilities"))
        .hasRedirectedUrl("/incidents/" + XZ);
    assertThat(mvc.get().uri("/incidents/" + XZ + "/remediation"))
        .hasRedirectedUrl("/incidents/" + XZ);
    assertThat(mvc.get().uri("/incidents/" + XZ))
        .bodyText()
        .doesNotContain("<dt>CVSS</dt>", "aria-label=\"Sekcje\"", "/vulnerabilities\"");
    assertThat(mvc.get().uri("/incidents/" + LOG4SHELL))
        .bodyText()
        .contains("aria-label=\"Sekcje\"", "/vulnerabilities\"", "/remediation\"");

    assertThat(mvc.get().uri("/cve/CVE-2021-44228")).bodyText().contains(LOG4SHELL, "2.17.1");
    // CVE z nieopublikowanych prac KDR nie zdradza się nawet w katalogu.
    assertThat(mvc.get().uri("/cve")).bodyText().doesNotContain("CVE-2024-3094");
    assertThat(mvc.get().uri("/cwe/CWE-506")).bodyText().doesNotContain("CVE-2024-3094");
    assertThat(mvc.get().uri("/cwe/CWE-502"))
        .bodyText()
        .contains(LOG4SHELL, "CVE-2021-44228", "Deserialization of Untrusted Data");
    assertThat(mvc.get().uri("/")).bodyText().contains("/cwe/CWE-502", "/cwe/CWE-917");
    assertThat(mvc.get().uri("/cwe?q=deserial"))
        .bodyText()
        .contains("CWE-502")
        .doesNotContain("CWE-79\"");
  }

  @Test
  void listFiltersByGroupProjectCategoryAndDates() {
    assertThat(mvc.get().uri("/incidents?org=acme&group=web"))
        .bodyText()
        .contains(LOG4SHELL, "id=\"f-group\"", "<option value=\"web\" selected>")
        .doesNotContain("INC-ACME-INFRA-");
    assertThat(mvc.get().uri("/incidents?org=acme&project=shop"))
        .bodyText()
        .contains(LOG4SHELL)
        .doesNotContain("INC-ACME-INFRA-");
    assertThat(mvc.get().uri("/incidents?category=phishing"))
        .bodyText()
        .contains(PHISHING)
        .doesNotContain(LOG4SHELL, "id=\"f-group\"");
    // Zakres dat obejmuje cały ostatni dzień.
    assertThat(mvc.get().uri("/incidents?from=2026-11-28&to=2026-11-28"))
        .bodyText()
        .contains(LOG4SHELL)
        .doesNotContain(PHISHING);
    assertThat(mvc.get().uri("/incidents?from=2026-11-29"))
        .bodyText()
        .contains(PHISHING)
        .doesNotContain(LOG4SHELL);
  }

  @Test
  void typedIncidentIdRedirectsToIncident() {
    assertThat(mvc.get().uri("/incidents?q=" + LOG4SHELL.toLowerCase()))
        .hasStatus3xxRedirection()
        .hasRedirectedUrl("/incidents/" + LOG4SHELL);
  }

  @Test
  void draftsAreHiddenFromAnonymous() {
    assertThat(mvc.get().uri("/incidents/" + DRAFT)).hasStatus(404);
    assertThat(mvc.get().uri("/incidents?q=podejrzane logowania")).bodyText().doesNotContain(DRAFT);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/account/notifications",
        "/incidents/new",
        "/admin",
        "/informants",
        "/informants/INF-0193",
        "/orgs/kdr/informants/new"
      })
  void protectedPagesRedirectAnonymousToLogin(String url) {
    assertThat(mvc.get().uri(url)).hasStatus3xxRedirection().redirectedUrl().endsWith("/login");
  }

  @Test
  void apiListsPublishedIncidentsAndRejectsUnknownFilters() {
    assertThat(mvc.get().uri("/api/v1/incidents?org=acme&project=shop&size=1"))
        .hasStatusOk()
        .hasContentTypeCompatibleWith("application/json")
        .bodyJson()
        .hasPathSatisfying("$.size", v -> v.assertThat().isEqualTo(1))
        .hasPathSatisfying("$.items.length()", v -> v.assertThat().isEqualTo(1))
        .hasPathSatisfying("$.items[0].organization.slug", v -> v.assertThat().isEqualTo("acme"));
    assertThat(mvc.get().uri("/api/v1/incidents?size=100"))
        .bodyText()
        .contains(LOG4SHELL, PHISHING)
        .doesNotContain(DRAFT, "INF-0193\"", "@incydentariusz.local");
    for (String filter :
        List.of("status=DRAFT", "severity=bzdura", "from=jutro", "project=shop", "page=x")) {
      assertThat(mvc.get().uri("/api/v1/incidents?" + filter))
          .as(filter)
          .hasStatus(400)
          .hasContentTypeCompatibleWith("application/problem+json");
    }
    assertThat(mvc.get().uri("/feeds/incidents.atom?status=DRAFT")).hasStatus(400);
    for (String id : List.of(DRAFT, "INC-XXX-YYY-2026-0001", "nie-id")) {
      assertThat(mvc.get().uri("/api/v1/incidents/" + id)).as(id).hasStatus(404);
    }
    assertThat(mvc.get().uri("/api/v1/nic")).hasStatus(404);
    assertThat(mvc.head().uri("/feeds/incidents.atom")).hasStatusOk();
  }

  @Test
  void apiShowsPublishedDetailsOnly() {
    assertThat(mvc.get().uri("/api/v1/incidents/" + LOG4SHELL))
        .hasStatusOk()
        .bodyJson()
        .hasPathSatisfying("$.incident.id", v -> v.assertThat().isEqualTo(LOG4SHELL))
        .hasPathSatisfying(
            "$.incident.detectedAt", v -> v.assertThat().asString().matches("\\d{4}-.*Z"))
        .hasPathSatisfying(
            "$.remediationReport.vulnerabilities[0].id",
            v -> v.assertThat().isEqualTo("CVE-2021-44228"));
    // CVE podpięte przed publikacją raportu nie są publiczne (R-VULN-4).
    assertThat(mvc.get().uri("/api/v1/incidents/" + XZ))
        .hasStatusOk()
        .bodyText()
        .contains("\"remediationReport\":null")
        .doesNotContain("CVE-2024-3094", "CWE-506");
  }

  @Test
  void feedSupportsConditionalRequests() {
    MvcTestResult feed = mvc.get().uri("/feeds/incidents.atom?org=acme").exchange();
    assertThat(feed)
        .hasStatusOk()
        .hasContentTypeCompatibleWith("application/atom+xml")
        .bodyText()
        .contains(LOG4SHELL, "/feeds/incidents.atom?org=acme</id>")
        .doesNotContain(DRAFT, PHISHING);
    String etag = feed.getResponse().getHeader("ETag");
    assertThat(mvc.get().uri("/feeds/incidents.atom?org=acme").header("If-None-Match", etag))
        .hasStatus(304);
  }

  @Test
  void anonymousCannotPost() {
    assertThat(
            mvc.post()
                .uri("/incidents/" + LOG4SHELL + "/status")
                .with(csrf())
                .param("status", "RESOLVED"))
        .hasStatus3xxRedirection()
        .redirectedUrl()
        .endsWith("/login");
    for (String section : List.of("timeline", "iocs", "references")) {
      assertThat(mvc.post().uri("/incidents/" + LOG4SHELL + "/" + section).with(csrf()))
          .hasStatus3xxRedirection()
          .redirectedUrl()
          .endsWith("/login");
    }
    assertThat(mvc.post().uri("/incidents/" + LOG4SHELL + "/remediation/publish").with(csrf()))
        .hasStatus3xxRedirection()
        .redirectedUrl()
        .endsWith("/login");
    assertThat(mvc.post().uri("/admin/cwe/import").with(csrf()))
        .hasStatus3xxRedirection()
        .redirectedUrl()
        .endsWith("/login");
  }

  @Test
  void administratorLogsInWithConfiguredPassword() {
    assertThat(login("Informator@example.test", "haslo-testowe-1"))
        .hasStatus3xxRedirection()
        .hasRedirectedUrl("/");
  }

  @Test
  void wrongPasswordAndAccountWithoutPasswordAreRejected() {
    assertThat(login("informator@example.test", "zle-haslo-testowe"))
        .hasRedirectedUrl("/login?error");
    assertThat(login("kontakt@koder95.pl", "haslo-testowe-1")).hasRedirectedUrl("/login?error");
  }

  private MvcTestResult login(String email, String password) {
    return mvc.post()
        .uri("/login")
        .with(csrf())
        .param("username", email)
        .param("password", password)
        .exchange();
  }

  @Test
  void responsesCarrySecurityHeaders() {
    assertThat(mvc.get().uri("/"))
        .headers()
        .containsHeader("Content-Security-Policy")
        .containsHeader("X-Content-Type-Options");
  }

  @Test
  void registrationNeedsConfirmedAddress() {
    String email = "nowa.osoba@example.test";
    assertThat(
            mvc.post()
                .uri("/register")
                .with(csrf())
                .param("displayName", "Nowa Osoba")
                .param("email", email)
                .param("password", "haslo-nowej-osoby")
                .param("terms", "true"))
        .hasRedirectedUrl("/register?sent=1");
    assertThat(mvc.get().uri("/register?sent=1")).bodyText().contains("Sprawdź skrzynkę");

    ArgumentCaptor<SimpleMailMessage> mail = ArgumentCaptor.forClass(SimpleMailMessage.class);
    verify(mailSender, atLeastOnce()).send(mail.capture());
    assertThat(mail.getValue().getTo()).containsExactly(email);
    String link =
        mail.getValue()
            .getText()
            .lines()
            .filter(l -> l.contains("token="))
            .findFirst()
            .orElseThrow()
            .strip();
    assertThat(link).startsWith("http://localhost:8080/register/confirm?token=");

    assertThat(login(email, "haslo-nowej-osoby")).hasRedirectedUrl("/login?unconfirmed");
    assertThat(login(email, "zle-haslo-osoby")).hasRedirectedUrl("/login?error");
    assertThat(mvc.get().uri(link.substring("http://localhost:8080".length())))
        .hasRedirectedUrl("/login?confirmed");
    assertThat(login(email, "haslo-nowej-osoby")).hasRedirectedUrl("/");
  }

  @Test
  void registrationNeedsTermsAndExplainsDataUse() {
    assertThat(mvc.get().uri("/register"))
        .bodyText()
        .contains("name=\"terms\"", "co najmniej 16 lat", "href=\"/privacy\"");
    assertThat(
            mvc.post()
                .uri("/register")
                .with(csrf())
                .param("displayName", "Bez Zgody")
                .param("email", "bez.zgody@example.test")
                .param("password", "haslo-bez-zgody"))
        .hasStatusOk()
        .bodyText()
        .contains("zaakceptuj regulamin");
    assertThat(users.findByEmail("bez.zgody@example.test")).isEmpty();
  }

  @Test
  void legalPagesNameOperatorAndRealRetention() {
    assertThat(mvc.get().uri("/"))
        .bodyText()
        .contains("Serwis prowadzi Osoba &lt;testowa&gt;", "href=\"/terms\"");
    assertThat(mvc.get().uri("/privacy"))
        .bodyText()
        .contains("Osoba &lt;testowa&gt;", "po 7 dniach", "<h2>Twoje prawa</h2>", "JSESSIONID")
        .doesNotContain("Osoba <testowa>", "niepełny");
    assertThat(mvc.get().uri("/contact")).bodyText().contains("kontakt&#64;operator.test");
  }

  @Test
  void reporterNameIsOnlyForTeam() {
    String page = "/incidents/" + LOG4SHELL;
    String author =
        jdbcTemplate.queryForObject(
            "select u.display_name from incident i join app_user u on u.id = i.author_id"
                + " where i.public_id = ?",
            String.class,
            LOG4SHELL);
    assertThat(mvc.get().uri(page).with(user(ANALYST).roles("READER")))
        .bodyText()
        .contains("<dt>Zgłosił</dt><dd>" + author);
    for (var guest : List.of(anonymous(), user(REPORTER).roles("READER"))) {
      assertThat(mvc.get().uri(page).with(guest)).bodyText().doesNotContain("Zgłosił", author);
    }
  }

  @Test
  void registrationRejectsWeakPasswordAndUnknownLinks() {
    assertThat(
            mvc.post()
                .uri("/register")
                .with(csrf())
                .param("displayName", "Krótkie Hasło")
                .param("email", "krotkie@example.test")
                .param("password", "krotkie")
                .param("terms", "true"))
        .hasStatusOk()
        .bodyText()
        .contains("co najmniej 12 znaków", "value=\"krotkie@example.test\"");
    assertThat(mvc.get().uri("/register/confirm?token=nieznany"))
        .hasRedirectedUrl("/register")
        .flash()
        .containsKey("flashError");
  }

  @Test
  void repeatedFailuresBlockLoginForAWhile() {
    for (int i = 0; i < 5; i++) {
      assertThat(login(ANALYST, "zle-haslo-" + i)).hasRedirectedUrl("/login?error");
    }
    assertThat(login(ANALYST, DEMO_PASSWORD)).hasRedirectedUrl("/login?blocked");
    assertThat(mvc.get().uri("/login?blocked=1")).bodyText().contains("Za dużo nieudanych prób");
  }

  @Test
  void anonymousFollowLeadsToLogin() {
    assertThat(mvc.get().uri("/orgs/acme"))
        .bodyText()
        .contains("href=\"/login\" class=\"btn-primary\" title=\"Zaloguj się, aby subskrybować\"");
    assertThat(mvc.post().uri("/orgs/acme/subscribe").with(csrf()))
        .hasStatus3xxRedirection()
        .redirectedUrl()
        .endsWith("/login");
  }

  @Test
  void unsubscribeLinkWithUnknownTokenChangesNothing() {
    assertThat(mvc.get().uri("/unsubscribe?token=nieznany"))
        .hasStatusOk()
        .bodyText()
        .contains("Nieprawidłowy link");
    // Wypis jednym kliknięciem z klienta poczty: bez sesji i bez tokenu CSRF.
    assertThat(mvc.post().uri("/unsubscribe").param("token", "nieznany"))
        .hasStatusOk()
        .bodyText()
        .contains("Nic do zrobienia");
  }

  /** Analityk ACME: pełna obsługa incydentów ACME, nic poza nią. */
  @Nested
  @WithMockUser(username = ANALYST)
  class AcmeAnalyst {

    @ParameterizedTest
    @ValueSource(
        strings = {
          "/",
          "/incidents/new",
          "/account/notifications",
          "/account/subscriptions",
          "/orgs/acme/members"
        })
    void accountPagesRender(String url) {
      assertThat(mvc.get().uri(url))
          .hasStatusOk()
          .bodyText()
          .contains("Wyloguj", "Subskrypcje", "Anna Analityk")
          .doesNotContain("Załóż konto</a>", "{{");
    }

    @Test
    void reportFormOffersOnlyOwnOrganization() {
      assertThat(mvc.get().uri("/incidents/new"))
          .bodyText()
          .contains("value=\"acme/web\"")
          .doesNotContain("value=\"or1/ops\"", "value=\"kdr/sec\"");
    }

    @Test
    void editFormIsPrefilled() {
      assertThat(mvc.get().uri("/incidents/" + LOG4SHELL + "/edit"))
          .hasStatusOk()
          .bodyText()
          .contains(
              "value=\"Zdalne wykonanie kodu w sklepie",
              "value=\"2026-11-28\"",
              "value=\"09:14\"",
              "value=\"rce\" checked",
              "<option value=\"shop\" selected>")
          .doesNotContain("name=\"cvssScore\"");
    }

    @Test
    void draftIsVisibleWithPublishActionAndOnOrganizationPage() {
      assertThat(mvc.get().uri("/incidents/" + DRAFT))
          .hasStatusOk()
          .bodyText()
          .contains("Szkic", "Usuń szkic", "<option value=\"PUBLISHED\">Opublikowany</option>");
      assertThat(mvc.get().uri("/orgs/acme")).bodyText().contains("Szkice", DRAFT);
    }

    @Test
    void timeOfDayCanBeOmitted() {
      RequestPostProcessor self = user(ANALYST).roles("READER");
      Map<String, String> fields =
          new HashMap<>(
              Map.of(
                  "target", "acme/infra",
                  "title", "Zdarzenie bez godziny",
                  "severity", "LOW",
                  "detectedOn", YEAR + "-03-07",
                  "detectedTime", "",
                  "occurredOn", YEAR + "-03-07",
                  "occurredTime", "23:10"));
      String location = post("/incidents", self, fields).getResponse().getRedirectedUrl();
      assertThat(mvc.get().uri("/incidents/new"))
          .bodyText()
          .containsPattern("name=\"detectedTime\"[^>]*value=\"\\d\\d:\\d\\d\"")
          .containsPattern("name=\"occurredTime\"[^>]*value=\"\"");
      assertThat(location).startsWith("/incidents/INC-ACME-");
      assertThat(mvc.get().uri(location))
          .bodyText()
          .contains("Wykryto 07.03." + YEAR)
          .doesNotContain("07.03." + YEAR + " 12:00");
      assertThat(mvc.get().uri(location + "/edit"))
          .bodyText()
          .containsPattern("name=\"detectedOn\"[^>]*value=\"" + YEAR + "-03-07\"")
          .containsPattern("name=\"detectedTime\"[^>]*value=\"\"")
          .containsPattern("name=\"occurredTime\"[^>]*value=\"23:10\"");

      post(location + "/status", self, Map.of("status", "PUBLISHED"));
      String id = location.substring("/incidents/".length());
      assertThat(mvc.get().uri("/api/v1/incidents/" + id))
          .bodyJson()
          .hasPathSatisfying("$.incident.detectedDateOnly", v -> v.assertThat().isEqualTo(true))
          .hasPathSatisfying(
              "$.incident.detectedAt", v -> v.assertThat().isEqualTo(YEAR + "-03-07T11:00:00Z"));

      // Ten sam dzień z godziną to zmiana widoczna w historii.
      fields.put("detectedTime", "12:00");
      fields.put("occurredTime", "");
      assertThat(post(location, self, fields)).hasRedirectedUrl(location);
      assertThat(mvc.get().uri(location)).bodyText().contains("Wykryto 07.03." + YEAR + " 12:00");
      assertThat(mvc.get().uri(location)).bodyText().contains("wykrycie, wystąpienie");

      fields.put("occurredOn", "");
      fields.put("occurredTime", "10:00");
      assertThat(post(location, self, fields)).bodyText().contains("Podaj datę wystąpienia");
      fields.put("occurredTime", "późno");
      assertThat(post(location, self, fields))
          .bodyText()
          .contains("Popraw pola: godzina wystąpienia.");
    }

    @Test
    void leakedDataIsShownAndHiddenWithDetails() {
      Map<String, String> fields =
          new HashMap<>(
              Map.of(
                  "target",
                  "acme/infra",
                  "title",
                  "Wyciek z kopii zapasowej",
                  "severity",
                  "HIGH",
                  "detectedOn",
                  YEAR + "-12-07",
                  "detectedTime",
                  "08:15",
                  "categories",
                  "phishing",
                  "leakedData",
                  "HEALTH",
                  "leakedDataNote",
                  "około <i>200</i> osób"));
      assertThat(mvc.post().uri("/incidents").with(csrf()).params(form(fields)))
          .bodyText()
          .contains("tylko przy kategorii dotyczącej wycieku danych");
      fields.put("categories", "data-leak");
      String location =
          mvc.post()
              .uri("/incidents")
              .with(csrf())
              .params(form(fields))
              .exchange()
              .getResponse()
              .getRedirectedUrl();
      String id = location.substring(location.lastIndexOf('/') + 1);
      incidentService.changeStatus(IncidentId.parse(id), IncidentStatus.PUBLISHED);
      String[] secret = {"Rodzaj danych", "Dane o zdrowiu", "około &lt;i&gt;200&lt;/i&gt; osób"};
      assertThat(mvc.get().uri(location)).bodyText().contains(secret);
      assertThat(mvc.get().uri(location).with(anonymous())).bodyText().contains(secret);
      assertThat(mvc.get().uri("/api/v1/incidents/" + id)).bodyText().contains("HEALTH", "200");
      assertThat(mvc.get().uri(location + "/edit"))
          .bodyText()
          .contains("name=\"leakedData\" value=\"HEALTH\" checked");

      incidentService.hideDetails(IncidentId.parse(id), true);
      assertThat(mvc.get().uri(location)).bodyText().contains(secret);
      assertThat(mvc.get().uri(location).with(anonymous()))
          .hasStatusOk()
          .bodyText()
          .contains("Wyciek danych")
          .doesNotContain("Rodzaj danych", "Dane o zdrowiu", "około &lt;i&gt;");
      assertThat(mvc.get().uri("/api/v1/incidents/" + id))
          .bodyText()
          .contains("data-leak")
          .doesNotContain("HEALTH", "osób");
    }

    @Test
    void reportEditPublishAndResolveIncident() {
      MvcTestResult created =
          mvc.post()
              .uri("/incidents")
              .with(csrf())
              .params(
                  form(
                      Map.of(
                          "target",
                          "acme/infra",
                          "title",
                          "Nieudana próba logowania <b>siłowego</b>",
                          "summary",
                          "Seria prób logowania na konto serwisowe.",
                          "description",
                          "### Przebieg\n\n<script>alert(1)</script>",
                          "severity",
                          "LOW",
                          "detectedOn",
                          YEAR + "-12-07",
                          "detectedTime",
                          "08:15",
                          "categories",
                          "recon")))
              .exchange();
      assertThat(created).hasStatus3xxRedirection();
      String location = created.getResponse().getRedirectedUrl();
      assertThat(location).startsWith("/incidents/INC-ACME-INFRA-" + YEAR + "-");

      assertThat(mvc.get().uri(location))
          .hasStatusOk()
          .bodyText()
          .contains(
              "Nieudana próba logowania &lt;b&gt;siłowego&lt;/b&gt;",
              "<h3>Przebieg</h3>",
              "&lt;script&gt;alert(1)&lt;/script&gt;",
              "Szkic",
              "Zgłosił",
              "Anna Analityk")
          .doesNotContain("<script>alert(1)</script>");

      assertThat(
              mvc.post()
                  .uri(location)
                  .with(csrf())
                  .params(
                      form(
                          Map.of(
                              "title",
                              "Atak siłowy na konto serwisowe",
                              "severity",
                              "MEDIUM",
                              "detectedOn",
                              YEAR + "-12-07",
                              "detectedTime",
                              "08:15"))))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl(location);

      assertThat(mvc.post().uri(location + "/status").with(csrf()).param("status", "PUBLISHED"))
          .hasStatus3xxRedirection();
      // Bez określonej słabości nie ma analizy: odmowa prowadzi do zakładki CVE/CWE.
      RequestPostProcessor visitor = user("ktos@example.test").roles();
      assertThat(mvc.get().uri(location))
          .bodyText()
          .contains(
              "Określanie słabości",
              "Określ słabość przed analizą",
              "prawdopodobną przyczynę incydentu",
              "href=\"" + location + "/vulnerabilities\"");
      assertThat(mvc.get().uri(location).with(visitor))
          .bodyText()
          .contains("Opublikowany")
          .doesNotContain("Określanie słabości", "Określ słabość", "Dlaczego pytamy o CWE");
      assertThat(
              mvc.post()
                  .uri(location + "/status")
                  .with(csrf())
                  .param("status", "INVESTIGATING")
                  .param("back", location))
          .hasRedirectedUrl(location + "/vulnerabilities")
          .flash()
          .extractingByKey("flashError")
          .asString()
          .contains("CWE-20");
      assertThat(
              mvc.post()
                  .uri(location + "/vulnerabilities")
                  .with(csrf())
                  .param("reference", "CWE-20"))
          .flash()
          .containsEntry("flash", "Podpięto CWE-20.");
      assertThat(mvc.get().uri(location)).bodyText().doesNotContain("Określ słabość");
      assertThat(mvc.get().uri(location + "/vulnerabilities"))
          .bodyText()
          .contains("Dlaczego pytamy o CWE")
          .doesNotContain("Określ słabość");
      assertThat(mvc.post().uri(location + "/status").with(csrf()).param("status", "INVESTIGATING"))
          .hasRedirectedUrl(location);
      long weakness = linkId(body(location + "/vulnerabilities"), "CWE-20");
      assertThat(mvc.post().uri(location + "/vulnerabilities/" + weakness + "/delete").with(csrf()))
          .flash()
          .extractingByKey("flashError")
          .asString()
          .contains("jedyne CWE");
      assertThat(mvc.post().uri(location + "/status").with(csrf()).param("status", "RESOLVED"))
          .hasStatus3xxRedirection();

      assertThat(mvc.get().uri(location).with(user("ktos@example.test").roles()))
          .bodyText()
          .contains("Atak siłowy na konto serwisowe", "Rozwiązany")
          .doesNotContain("Zmień status", "/edit\"");
    }

    @Test
    void linksVulnerabilitiesAndPublishesRemediationReport() {
      String location =
          mvc.post()
              .uri("/incidents")
              .with(csrf())
              .params(
                  form(
                      Map.of(
                          "target",
                          "acme/web",
                          "title",
                          "Luka w module płatności",
                          "severity",
                          "HIGH",
                          "detectedOn",
                          YEAR + "-12-10",
                          "detectedTime",
                          "12:00")))
              .exchange()
              .getResponse()
              .getRedirectedUrl();
      assertThat(mvc.post().uri(location + "/status").with(csrf()).param("status", "PUBLISHED"))
          .hasStatus3xxRedirection();
      String vulns = location + "/vulnerabilities";
      assertThat(mvc.get().uri(vulns))
          .bodyText()
          .contains("Podepnij CVE / CWE", "Brak podpiętych CVE/CWE", "Sklep internetowy");

      // Bez sieci nieznanego CVE nie da się pobrać z NVD: trzeba podać tytuł.
      assertThat(mvc.post().uri(vulns).with(csrf()).param("reference", "CVE-2099-0042"))
          .hasRedirectedUrl(vulns)
          .flash()
          .containsKey("flashError");
      assertThat(
              mvc.post()
                  .uri(vulns)
                  .with(csrf())
                  .params(
                      form(
                          Map.of(
                              "reference", "cve-2099-0042",
                              "status", "CONFIRMED",
                              "project", "shop",
                              "manualTitle", "Obejście <b>podpisu</b> płatności",
                              "manualCvss", "8,1"))))
          .flash()
          .containsEntry("flash", "Podpięto CVE-2099-0042.");
      assertThat(mvc.post().uri(vulns).with(csrf()).param("reference", "CWE-79"))
          .flash()
          .containsKey("flash");
      assertThat(mvc.post().uri(vulns).with(csrf()).param("reference", "CWE-79"))
          .flash()
          .containsEntry("flashError", "CWE-79 jest już podpięty do tego incydentu.");

      String page = body(vulns);
      assertThat(page)
          .contains("Obejście &lt;b&gt;podpisu&lt;/b&gt; płatności", "8.1", "Zmień stan")
          .doesNotContain("<b>podpisu</b>");
      long cve = linkId(page, "CVE-2099-0042");
      long cwe = linkId(page, "CWE-79");

      assertThat(
              mvc.post()
                  .uri(vulns + "/" + cwe)
                  .with(csrf())
                  .params(form(Map.of("status", "REMEDIATED", "fixedVersion", "1.0"))))
          .flash()
          .extractingByKey("flashError")
          .asString()
          .contains("nie można przejść");
      assertThat(
              mvc.post()
                  .uri(vulns + "/" + cve)
                  .with(csrf())
                  .params(
                      form(
                          Map.of(
                              "status", "REMEDIATED", "fixedVersion", "3.2.1", "project", "shop"))))
          .flash()
          .containsKey("flash");
      assertThat(mvc.get().uri(location + "/remediation"))
          .bodyText()
          .contains("Szkic raportu", "musi mieć status „Złagodzony”", "disabled");
      assertThat(mvc.post().uri(location + "/status").with(csrf()).param("status", "MITIGATED"))
          .hasStatus3xxRedirection();
      assertThat(mvc.get().uri(location + "/remediation"))
          .bodyText()
          .contains("Wpisy w stanie „Podejrzewane”: CWE-79.");

      mvc.post().uri(vulns + "/" + cwe).with(csrf()).param("status", "CONFIRMED").exchange();
      assertThat(
              mvc.post()
                  .uri(vulns + "/" + cwe)
                  .with(csrf())
                  .params(
                      form(
                          Map.of(
                              "status", "RISK_ACCEPTED",
                              "note", "Formularz kontaktowy zostaje do przebudowy."))))
          .flash()
          .containsKey("flash");
      assertThat(mvc.post().uri(location + "/remediation/publish").with(csrf()))
          .flash()
          .containsEntry("flashError", "Uzupełnij podsumowanie raportu.");

      assertThat(
              mvc.post()
                  .uri(location + "/remediation/summary")
                  .with(csrf())
                  .param("summary", "**Naprawiono** moduł płatności.<script>alert(1)</script>"))
          .hasRedirectedUrl(location + "/remediation");
      assertThat(mvc.post().uri(location + "/remediation/publish").with(csrf()))
          .flash()
          .containsKey("flash");

      // Po publikacji zmiany zespołu nie zmieniają tego, co widzą inni.
      // Jedyne CWE trzeba najpierw zastąpić innym (R-VULN-7).
      assertThat(mvc.post().uri(vulns).with(csrf()).param("reference", "CWE-20"))
          .flash()
          .containsKey("flash");
      assertThat(mvc.post().uri(vulns + "/" + cwe + "/delete").with(csrf()))
          .hasRedirectedUrl(vulns);
      var outsider = user("ktos@example.test").roles();
      assertThat(mvc.get().uri(location + "/remediation").with(outsider))
          .bodyText()
          .contains("<strong>Naprawiono</strong>", "3.2.1", "CWE-79", "Formularz kontaktowy")
          .doesNotContain("<script>alert(1)</script>", "Opublikuj");
      assertThat(mvc.get().uri(vulns)).bodyText().doesNotContain("edit-vuln-" + cwe);
      assertThat(mvc.get().uri("/cve/CVE-2099-0042").with(outsider))
          .bodyText()
          .contains(location.substring("/incidents/".length()), "Wpis ręczny", "8.1");
    }

    /** API i Atom pokazują widok gościa także zespołowi, a ukrycia nie zdradzają (R-INC-8). */
    @Test
    void apiAndFeedNeverContainHiddenDetails() throws Exception {
      RequestPostProcessor self = user(ANALYST);
      Map<String, String> form =
          new java.util.HashMap<>(
              Map.of(
                  "target",
                  "acme/web",
                  "title",
                  "Incydent do API",
                  "summary",
                  "Jawnepodsumowanie76",
                  "description",
                  "Opis76 **ważny**<script>x</script>",
                  "impact",
                  "Wplyw76",
                  "severity",
                  "HIGH",
                  "detectedOn",
                  "2026-12-01",
                  "detectedTime",
                  "10:00"));
      String location = post("/incidents", self, form).getResponse().getRedirectedUrl();
      String api = "/api/v1" + location;
      String id = location.substring("/incidents/".length());
      // Szkic jest niewidoczny nawet dla autora.
      assertThat(mvc.get().uri(api)).hasStatus(404);
      post(location + "/status", self, Map.of("status", "PUBLISHED"));
      post(location + "/iocs", self, Map.of("type", "DOMAIN", "value", "api76.example"));
      post(
          location + "/timeline",
          self,
          Map.of("type", "DETECTION", "on", "2026-12-01", "time", "10:00", "text", "Wpis76"));
      post(
          location + "/vulnerabilities",
          self,
          Map.of("reference", "CWE-79", "status", "CONFIRMED"));
      assertThat(mvc.get().uri(api))
          .hasStatusOk()
          .bodyText()
          .contains("Opis76 <strong>", "Wplyw76", "api76.example", "Wpis76")
          // Autorzy wpisów i nieopublikowane CWE nie są częścią API.
          .doesNotContain("<script>", "Anna Analityk", "CWE-79");
      assertThat(mvc.get().uri("/api/v1/incidents?ioc=api76.example")).bodyText().contains(id);
      // Na stronie autora wpisu widzi zespół, a goście i osoby spoza zespołu nie (R-DIAG-1).
      String author = "<p class=\"text-xs muted\">Anna Analityk</p>";
      assertThat(mvc.get().uri(location).with(self)).bodyText().contains("Wpis76", author);
      assertThat(mvc.get().uri(location).with(anonymous()))
          .bodyText()
          .contains("Wpis76")
          .doesNotContain(author);
      AppUser outsider = confirmed("obca76@example.test");
      assertThat(mvc.get().uri(location).with(user(outsider.getEmail())))
          .bodyText()
          .contains("Wpis76")
          .doesNotContain(author);

      form.put("hideDetails", "true");
      post(location, self, form);
      for (String url :
          List.of(
              api,
              "/api/v1/incidents?q=Jawnepodsumowanie76",
              "/feeds/incidents.atom?q=Jawnepodsumowanie76")) {
        assertThat(mvc.get().uri(url))
            .as(url)
            .hasStatusOk()
            .bodyText()
            .contains(id, "Jawnepodsumowanie76")
            .doesNotContain("Opis76", "Wplyw76", "api76.example", "Wpis76", "idden");
      }
      for (String search : List.of("ioc=api76.example", "q=Opis76", "q=Wplyw76")) {
        assertThat(mvc.get().uri("/api/v1/incidents?" + search))
            .as(search)
            .bodyText()
            .doesNotContain(id);
        assertThat(mvc.get().uri("/feeds/incidents.atom?" + search))
            .as(search)
            .bodyText()
            .doesNotContain(id);
      }
    }

    @Test
    void attachmentsStayInsideTheTeam() throws Exception {
      String incident = "/incidents/" + LOG4SHELL;
      String panel = "/orgs/acme/attachments";
      String filtered = panel + "?incident=" + LOG4SHELL;
      String button = "href=\"" + filtered.replace("=", "&#x3D;") + "\"";
      RequestPostProcessor analyst = user(ANALYST);
      List<RequestPostProcessor> outsiders =
          List.of(user("czytelnik@example.test"), user(REPORTER), user(MANAGER));
      String before = apiBody(incident);

      // Bez załączników zespół nie widzi przycisku, tylko możliwość dodania.
      assertThat(mvc.get().uri(incident))
          .bodyText()
          .contains("Dodaj załącznik")
          .doesNotContain(button);
      String secret = "zrzut-pamięci.txt";
      assertThat(upload(incident, analyst, "zly.exe", "MZ"))
          .hasRedirectedUrl(incident)
          .flash()
          .containsKey("flashError");
      assertThat(upload(incident, analyst, secret, "<script>alert(1)</script>"))
          .hasRedirectedUrl(filtered);
      assertThat(mvc.get().uri(incident)).bodyText().contains(button);
      assertThat(mvc.get().uri("/orgs/acme")).bodyText().contains(panel);
      String page = mvc.get().uri(filtered).exchange().getResponse().getContentAsString();
      assertThat(page).contains(secret, "25 B", LOG4SHELL, "Dodaj załącznik");
      assertThat(mvc.get().uri(panel + "?q=nic-takiego")).bodyText().contains("nic-takiego");
      String file = page.replaceAll("(?s).*?href=\"(" + panel + "/\\d+)\".*", "$1");
      assertThat(file).matches(panel + "/\\d+");

      MvcTestResult download = mvc.get().uri(file).exchange();
      assertThat(download).hasStatusOk().bodyText().isEqualTo("<script>alert(1)</script>");
      assertThat(download.getResponse().getContentType()).startsWith("text/plain");
      assertThat(download.getResponse().getHeader("Content-Disposition"))
          .startsWith("attachment;")
          .contains("zrzut-pami%C4%99ci.txt");
      assertThat(download.getResponse().getHeaders("X-Content-Type-Options"))
          .containsOnly("nosniff");
      assertThat(download.getResponse().getHeader("Cache-Control")).contains("no-store");

      // Cudzy i nieistniejący incydent wyglądają tak samo.
      for (String id : List.of(PHISHING, "INC-ACME-WEB-" + YEAR + "-9999", "bzdura")) {
        assertThat(mvc.get().uri(panel + "?incident=" + id)).hasStatus(404);
      }
      assertThat(mvc.get().uri(panel + "/999999")).hasStatus(404);

      for (String url : List.of(panel, filtered, file)) {
        assertThat(mvc.get().uri(url).with(anonymous()))
            .hasStatus3xxRedirection()
            .redirectedUrl()
            .endsWith("/login");
      }
      for (RequestPostProcessor as : outsiders) {
        // Istniejący i nieistniejący załącznik dają tę samą odpowiedź.
        for (String url : List.of(panel, filtered, file, panel + "/999999")) {
          assertThat(mvc.get().uri(url).with(as)).hasStatus(403);
        }
        assertThat(post(file + "/delete", as, Map.of())).hasStatus(403);
        assertThat(upload(incident, as, "a.txt", "x")).hasStatus(403);
        assertThat(upload("/incidents/" + DRAFT, as, "a.txt", "x")).hasStatus(404);
      }
      List<RequestPostProcessor> everyone = new ArrayList<>(outsiders);
      everyone.add(anonymous());
      for (RequestPostProcessor as : everyone) {
        for (String url :
            List.of(incident, "/orgs/acme", "/incidents?q=zrzut", "/feeds/incidents.atom", "/")) {
          assertThat(mvc.get().uri(url).with(as))
              .hasStatusOk()
              .bodyText()
              .doesNotContain("ałącznik", "/attachments", "zrzut-pami");
        }
      }
      assertThat(apiBody(incident)).isEqualTo(before);

      assertThat(post(file + "/delete", analyst, Map.of())).hasRedirectedUrl(filtered);
      assertThat(mvc.get().uri(file)).hasStatus(404);
      assertThat(mvc.get().uri(incident)).bodyText().doesNotContain(button);
    }

    @Test
    void tooLargeUploadIsRejectedBeforeCsrf() {
      assertThat(
              mvc.post()
                  .uri("/incidents/" + LOG4SHELL + "/attachments")
                  .contentType("multipart/form-data; boundary=x")
                  .content(new byte[13 * 1024 * 1024]))
          .hasStatus(413);
    }

    private String apiBody(String incident) throws Exception {
      return mvc.get().uri("/api/v1" + incident).exchange().getResponse().getContentAsString();
    }

    private MvcTestResult upload(
        String incident, RequestPostProcessor as, String name, String content) {
      return mvc.post()
          .uri(incident + "/attachments")
          .multipart()
          .file(new MockMultipartFile("file", name, null, content.getBytes(StandardCharsets.UTF_8)))
          .with(as)
          .with(csrf())
          .exchange();
    }

    @Test
    void dependenciesStayInsideTheTeam() throws Exception {
      String base = "/projects/acme/api/dependencies";
      String secret = "tajna-biblioteka";
      RequestPostProcessor analyst = user(ANALYST);
      assertThat(mvc.get().uri("/projects/acme/api")).bodyText().contains("href=\"" + base + "\"");
      assertThat(mvc.get().uri(base))
          .hasStatusOk()
          .bodyText()
          .contains("nie ma jeszcze zależności");
      assertThat(post(base, analyst, Map.of("ecosystem", "BZDURA", "name", "x", "version", "1")))
          .hasRedirectedUrl(base)
          .flash()
          .containsKey("flashError");
      long notifications = notificationRepository.count();
      String dependency =
          post(
                  base,
                  analyst,
                  Map.of(
                      "ecosystem",
                      "NPM",
                      "name",
                      secret,
                      "version",
                      "<b>1.0",
                      "purl",
                      "pkg:npm/" + secret + "@1.0"))
              .getResponse()
              .getRedirectedUrl();
      assertThat(dependency).startsWith(base + "/");
      post(
          dependency + "/vulnerabilities",
          analyst,
          Map.of(
              "reference", "CVE-2099-7777",
              "status", "CONFIRMED",
              "manualTitle", "Tajna luka",
              "manualCvss", "7,7"));
      post(
          dependency + "/vulnerabilities",
          analyst,
          Map.of("reference", "CVE-2021-44228", "status", "SUSPECTED"));
      post(dependency + "/vulnerabilities", analyst, Map.of("reference", "CWE-1188"));
      assertThat(mvc.get().uri(dependency))
          .hasStatusOk()
          .bodyText()
          .contains("CVE-2099-7777", "Tajna luka", "7.7", "&lt;b&gt;1.0", "/cve/CVE-2021-44228")
          // CVE znanego tylko z zależności nie ma w katalogu, więc nie ma też odnośnika.
          .doesNotContain("/cve/CVE-2099-7777", "<b>1.0");
      assertThat(mvc.get().uri(base + "?q=TAJNA")).bodyText().contains(secret, "CVE-2099-7777");
      assertThat(
              mvc.get().uri("/projects/acme/shop/dependencies/" + dependency.replaceAll(".*/", "")))
          .hasStatus(404);

      // Zespół incydentu z tym samym CVE dostaje podpowiedź.
      String vulnerabilities = "/incidents/" + LOG4SHELL + "/vulnerabilities";
      assertThat(mvc.get().uri(vulnerabilities))
          .bodyText()
          .contains("Zależności z tym samym CVE", secret, dependency);

      // Gość trafia na logowanie, a konta bez roli analityka w organizacji dostają 403.
      for (String url : List.of(base, dependency)) {
        assertThat(mvc.get().uri(url).with(anonymous()))
            .hasStatus3xxRedirection()
            .redirectedUrl()
            .endsWith("/login");
      }
      List<RequestPostProcessor> outsiders =
          List.of(user("czytelnik@example.test"), user(REPORTER), user(MANAGER));
      for (RequestPostProcessor as : outsiders) {
        assertThat(mvc.get().uri(base).with(as)).hasStatus(403);
        assertThat(mvc.get().uri(dependency).with(as)).hasStatus(403);
        assertThat(mvc.get().uri(base + "/999999").with(as)).hasStatus(403);
        assertThat(post(dependency + "/delete", as, Map.of())).hasStatus(403);
        assertThat(post(dependency + "/vulnerabilities", as, Map.of("reference", "CWE-79")))
            .hasStatus(403);
      }

      // Zależności nie ma w żadnym publicznym kanale (R-DEP-3), także dla jej własnego zespołu.
      List<RequestPostProcessor> everyone = new ArrayList<>(outsiders);
      everyone.add(anonymous());
      everyone.add(analyst);
      for (RequestPostProcessor as : everyone) {
        assertThat(mvc.get().uri("/cve/CVE-2099-7777").with(as)).hasStatus(404);
        for (String url :
            List.of(
                "/",
                "/orgs/acme",
                "/projects/acme/api",
                "/cve",
                "/cwe/CWE-1188",
                "/incidents?q=" + secret,
                "/incidents/" + LOG4SHELL,
                "/incidents/" + LOG4SHELL + "/remediation",
                "/api/v1/incidents?q=" + secret,
                "/api/v1/incidents/" + LOG4SHELL,
                "/feeds/incidents.atom",
                "/vulnerabilities/suggest?q=CVE-2099-7777")) {
          var page = mvc.get().uri(url).with(as).exchange();
          if (page.getResponse().getStatus() == 200) {
            String body = page.getResponse().getContentAsString();
            assertThat(
                    url.contains("q=" + secret)
                        ? body.replace("\"" + secret + "\"", "")
                            .replace("q&#x3D;" + secret, "")
                            .replace("?q=" + secret, "")
                        : body)
                .as(url)
                .doesNotContain(secret, "Tajna luka", "CVE-2099-7777");
          }
        }
        if (as != analyst) {
          assertThat(mvc.get().uri(vulnerabilities).with(as))
              .bodyText()
              .doesNotContain(secret, "Zależności z tym samym CVE");
          assertThat(mvc.get().uri("/projects/acme/api").with(as))
              .bodyText()
              .doesNotContain("/dependencies");
        }
      }
      assertThat(notificationRepository.count()).isEqualTo(notifications);

      assertThat(post(dependency + "/delete", analyst, Map.of())).hasRedirectedUrl(base);
      assertThat(mvc.get().uri(dependency)).hasStatus(404);
    }

    @Test
    void suggestsCatalogEntriesAndKeepsOtherOrganizationsOut() {
      assertThat(mvc.get().uri("/vulnerabilities/suggest?q=CVE-2021"))
          .hasStatusOk()
          .bodyText()
          .contains("\"id\":\"CVE-2021-44228\"");
      assertThat(mvc.get().uri("/vulnerabilities/suggest?q=x")).bodyText().isEqualTo("[]");

      assertThat(mvc.get().uri("/incidents/" + XZ + "/vulnerabilities"))
          .hasRedirectedUrl("/incidents/" + XZ);
      assertThat(
              mvc.post()
                  .uri("/incidents/" + XZ + "/vulnerabilities")
                  .with(csrf())
                  .param("reference", "CWE-79"))
          .hasStatus(403);
      assertThat(mvc.post().uri("/incidents/" + XZ + "/remediation/publish").with(csrf()))
          .hasStatus(403);
      assertThat(mvc.post().uri("/admin/cwe/import").with(csrf())).hasStatus(403);
    }

    @Test
    void invalidTransitionShowsErrorMessage() {
      MvcTestResult result =
          mvc.post()
              .uri("/incidents/" + LOG4SHELL + "/status")
              .with(csrf())
              .param("status", "DRAFT")
              .exchange();
      assertThat(result).hasStatus3xxRedirection().flash().containsKey("flashError");
    }

    @Test
    void invalidFormIsRenderedAgainWithMessage() {
      assertThat(
              mvc.post()
                  .uri("/incidents")
                  .with(csrf())
                  .params(
                      form(
                          Map.of(
                              "target", "acme/web",
                              "title", "  ",
                              "severity", "HIGH",
                              "detectedOn", "jutro"))))
          .hasStatusOk()
          .bodyText()
          .contains("Popraw pola: data wykrycia.", "Zgłoś incydent");

      assertThat(
              mvc.post()
                  .uri("/incidents")
                  .with(csrf())
                  .params(
                      form(
                          Map.of(
                              "target",
                              "acme/old",
                              "title",
                              "Do archiwum",
                              "severity",
                              "LOW",
                              "detectedOn",
                              YEAR + "-01-01",
                              "detectedTime",
                              "00:00"))))
          .hasStatusOk()
          .bodyText()
          .contains("zarchiwizowana");
    }

    @Test
    void documentsDiagnosisWhichHiddenDetailsRemoveFromResponse() {
      RequestPostProcessor self = user(ANALYST).roles("READER");
      RequestPostProcessor visitor = user("ktos@example.test").roles();
      String location =
          post(
                  "/incidents",
                  self,
                  Map.of(
                      "target",
                      "acme/web",
                      "title",
                      "Incydent z diagnozą",
                      "severity",
                      "HIGH",
                      "detectedOn",
                      "2026-12-01",
                      "detectedTime",
                      "10:00"))
              .getMvcResult()
              .getResponse()
              .getRedirectedUrl();
      // Cudzy szkic nie istnieje dla osoby spoza zespołu.
      assertThat(post(location + "/iocs", visitor, Map.of("type", "FILE", "value", "x")))
          .hasStatus(404);
      post(location + "/status", self, Map.of("status", "PUBLISHED"));

      assertThat(
              post(
                  location + "/timeline",
                  self,
                  Map.of(
                      "type",
                      "DETECTION",
                      "on",
                      "2026-12-01",
                      "time",
                      "10:05",
                      "text",
                      "**Alarm** osiczasu77 <script>alert(1)</script>")))
          .hasRedirectedUrl(location + "#timeline");
      post(location + "/iocs", self, Map.of("type", "URL", "value", "hxxps://ioc77[.]example/A"));
      post(
          location + "/references",
          self,
          Map.of("label", "Raport zrodlo77", "url", "https://cert.example/77"));

      assertThat(mvc.get().uri(location))
          .bodyText()
          .contains("timeline-new", "iocs-new", "references-new", "Usuń wpis");
      assertThat(mvc.get().uri(location).with(visitor))
          .bodyText()
          .contains(
              "<strong>Alarm</strong> osiczasu77",
              "Wykrycie",
              "https://ioc77.example/A",
              "IoC to ślady, które mógł zostawić atak",
              "href=\"https://cert.example/77\"")
          .doesNotContain(
              "<script>alert(1)",
              "href=\"https://ioc77.example",
              "<dialog",
              "timeline-new",
              "Usuń wpis");

      // Godziny są podane pod datą, a wpis bez godziny jest pierwszy w swoim dniu (R-DIAG-1).
      post(
          location + "/timeline",
          self,
          Map.of("type", "NOTE", "on", "2026-12-01", "time", "", "text", "Bezgodziny77"));
      assertThat(mvc.get().uri(location).with(visitor))
          .bodyText()
          .containsOnlyOnce(">01.12.2026</time>")
          .contains(">10:05</time>")
          .doesNotContain(">12:00</time>")
          .containsSubsequence(">01.12.2026</time>", "Bezgodziny77", "osiczasu77");
      assertThat(mvc.get().uri(location))
          .bodyText()
          .contains("data-dialog-date=\"2026-12-01\"")
          .containsPattern("id=\"timeline-new-time\"[^>]*value=\"\\d\\d:\\d\\d\"")
          .containsPattern("name=\"time\"[^>]*value=\"10:05\"");
      assertThat(
              post(
                  location + "/timeline",
                  self,
                  Map.of("type", "NOTE", "on", "", "time", "10:00", "text", "x")))
          .flash()
          .containsEntry("flashError", "Podaj datę wpisu.");

      // Odrzucony formularz wraca z wpisaną treścią i powodem.
      MvcTestResult rejected =
          post(
              location + "/timeline",
              self,
              Map.of(
                  "type",
                  "NOTE",
                  "on",
                  "2999-01-01",
                  "time",
                  "00:00",
                  "text",
                  "Długa treść do zachowania"));
      assertThat(rejected).flash().containsKeys("flashError", "rejected");
      assertThat(
              mvc.get()
                  .uri(location)
                  .flashAttr("rejected", rejected.getMvcResult().getFlashMap().get("rejected")))
          .bodyText()
          .contains("data-dialog-auto", "Długa treść do zachowania", "przyszłości");
      assertThat(post(location + "/iocs", self, Map.of("type", "IP", "value", "nie-adres")))
          .flash()
          .containsKey("flashError");
      assertThat(post(location + "/timeline/999999/delete", self, Map.of())).hasStatus(404);

      for (String section : List.of("timeline", "iocs", "references")) {
        assertThat(post(location + "/" + section, visitor, Map.of())).hasStatus(403);
        assertThat(post(location + "/" + section + "/1/delete", visitor, Map.of())).hasStatus(403);
      }

      incidentService.hideDetails(
          IncidentId.parse(location.substring("/incidents/".length())), true);
      assertThat(mvc.get().uri(location).with(visitor))
          .hasStatusOk()
          .bodyText()
          .doesNotContain("osiczasu77", "ioc77", "zrodlo77", "Oś czasu", "IoC", "Źródła", "ukryt");
      assertThat(mvc.get().uri(location)).bodyText().contains("osiczasu77", "ioc77", "zrodlo77");
    }

    @Test
    void historyPartiesAndIocSearchDoNotRevealHiddenDetails() throws Exception {
      // Zarządca wskazanej organizacji; analityk incydentu do niej nie należy.
      organizationService.create(
          "wsk", "Wskazana Spółka", users.findByEmail(MANAGER).orElseThrow());
      RequestPostProcessor manager = user(MANAGER).roles("READER");
      RequestPostProcessor self = user(ANALYST).roles("READER");
      RequestPostProcessor visitor = user("ktos@example.test").roles();
      Map<String, String> form =
          Map.of(
              "target",
              "acme/web",
              "title",
              "Incydent z historią",
              "description",
              "Dawnatresc88",
              "severity",
              "HIGH",
              "detectedOn",
              "2026-12-01",
              "detectedTime",
              "10:00",
              "affected",
              "wsk");
      String location =
          post("/incidents", self, form).getMvcResult().getResponse().getRedirectedUrl();
      String id = location.substring("/incidents/".length());
      assertThat(mvc.get().uri(location + "/revisions/1").with(visitor)).hasStatus(404);
      assertThat(mvc.get().uri(location + "/edit"))
          .bodyText()
          .contains("name=\"affected\" value=\"wsk\" checked")
          .doesNotContain("name=\"affected\" value=\"acme\"");

      Map<String, String> changed = new java.util.HashMap<>(form);
      changed.put("description", "Nowatresc88");
      post(location, self, changed);
      post(location + "/status", self, Map.of("status", "PUBLISHED"));
      post(location + "/iocs", self, Map.of("type", "DOMAIN", "value", "historia88.example"));

      assertThat(mvc.get().uri(location))
          .bodyText()
          .contains(
              "Utworzono szkic",
              "Zmieniono: opis",
              location + "/revisions/2",
              "/incidents?ioc&#x3D;historia88.example");
      assertThat(mvc.get().uri(location + "/revisions/2"))
          .hasStatusOk()
          .bodyText()
          .contains("Dawnatresc88", "Nowatresc88", "/revisions/1", "/revisions/3");
      assertThat(mvc.get().uri(location + "/revisions/99")).hasStatus(404);

      String party = "<li>Wskazana Spółka</li>";
      assertThat(mvc.get().uri(location)).bodyText().contains("(czeka na potwierdzenie)");
      assertThat(mvc.get().uri(location).with(visitor))
          .bodyText()
          .doesNotContain("Wskazana Spółka");
      assertThat(mvc.get().uri("/orgs/wsk/affected")).hasStatus(403);
      assertThat(mvc.get().uri("/orgs/wsk/affected").with(visitor)).hasStatus(403);
      String page =
          mvc.get()
              .uri("/orgs/wsk/affected")
              .with(manager)
              .exchange()
              .getMvcResult()
              .getResponse()
              .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
      assertThat(page).contains("Incydent z historią", "Potwierdź", "Odrzuć");
      var action = java.util.regex.Pattern.compile("/orgs/wsk/affected/\\d+").matcher(page);
      assertThat(action.find()).isTrue();
      assertThat(post(action.group(), self, Map.of("confirmed", "true"))).hasStatus(403);
      assertThat(post(action.group(), manager, Map.of("confirmed", "true")))
          .hasRedirectedUrl("/orgs/wsk/affected");
      assertThat(post(action.group(), manager, Map.of("confirmed", "false")))
          .flash()
          .containsKey("flashError");
      // Wniosek o ukrycie składa zarządca wskazanej organizacji, a rozstrzyga centrala.
      String request = action.group() + "/hide-request";
      assertThat(post(request, self, Map.of())).hasStatus(403);
      post(request, manager, Map.of("reason", "Powod88"));
      RequestPostProcessor admin = user(ADMIN).roles("ADMIN");
      String moderate = "/admin/affected/" + action.group().replaceAll(".*/", "");
      assertThat(mvc.get().uri("/admin/affected").with(admin))
          .hasStatusOk()
          .bodyText()
          .contains("Powod88", "Wniosek o ukrycie", "Zerwij");
      assertThat(mvc.get().uri("/admin/affected").with(manager)).hasStatus(403);
      assertThat(post(moderate, manager, Map.of("decision", "SEVER"))).hasStatus(403);
      post(moderate, admin, Map.of("decision", "HIDE"));
      assertThat(mvc.get().uri(location).with(visitor))
          .bodyText()
          .doesNotContain("Wskazana Spółka");
      assertThat(mvc.get().uri(location)).bodyText().contains("(ukryte przez centralę)");
      assertThat(post(moderate, admin, Map.of("decision", "SHOW")))
          .hasRedirectedUrl("/admin/affected");
      assertThat(mvc.get().uri(location).with(visitor))
          .bodyText()
          .contains("Historia zmian", "Status: Opublikowany", party)
          .doesNotContain("Utworzono szkic", "Zmieniono: opis", "/revisions/", "Dawnatresc88");
      assertThat(mvc.get().uri(location + "/revisions/2").with(visitor)).hasStatus(403);
      assertThat(mvc.get().uri("/incidents").param("ioc", "historia88[.]example").with(visitor))
          .bodyText()
          .contains(id);

      Map<String, String> hidden = new java.util.HashMap<>(changed);
      hidden.put("hideDetails", "true");
      post(location, self, hidden);
      assertThat(mvc.get().uri(location).with(visitor))
          .hasStatusOk()
          .bodyText()
          .doesNotContain("Historia zmian", "Powiązane incydenty", party, "historia88");
      assertThat(mvc.get().uri("/incidents").param("ioc", "historia88.example").with(visitor))
          .bodyText()
          .doesNotContain(id);
      assertThat(mvc.get().uri("/incidents").param("ioc", "historia88.example"))
          .bodyText()
          .contains(id);
      assertThat(mvc.get().uri(location)).bodyText().contains("Ukryto szczegóły");
    }

    @Test
    void hiddenDetailsAreVisibleOnlyToTeam() {
      MvcTestResult created =
          mvc.post()
              .uri("/incidents")
              .with(csrf())
              .params(
                  form(
                      Map.of(
                          "target",
                          "acme/web",
                          "title",
                          "Wyciek kluczy w repozytorium",
                          "summary",
                          "Jawne podsumowanie wycieku.",
                          "description",
                          "Klucz zaszyfrowanyklucz42 trafił do historii.",
                          "impact",
                          "Dostęp do kopii zapasowych.",
                          "severity",
                          "HIGH",
                          "detectedOn",
                          YEAR + "-12-09",
                          "detectedTime",
                          "09:30",
                          "hideDetails",
                          "true")))
              .exchange();
      String location = created.getResponse().getRedirectedUrl();
      assertThat(location).startsWith("/incidents/INC-ACME-WEB-" + YEAR + "-");
      assertThat(mvc.post().uri(location + "/status").with(csrf()).param("status", "PUBLISHED"))
          .hasStatus3xxRedirection();

      assertThat(mvc.get().uri(location))
          .bodyText()
          .contains("zaszyfrowanyklucz42", "Dostęp do kopii", "Szczegóły ukryte publicznie");
      assertThat(mvc.get().uri(location + "/edit"))
          .bodyText()
          .contains("name=\"hideDetails\" value=\"true\" checked");

      var outsider = user("ktos@example.test").roles();
      assertThat(mvc.get().uri(location).with(outsider))
          .hasStatusOk()
          .bodyText()
          .contains("Wyciek kluczy w repozytorium", "Jawne podsumowanie wycieku.")
          .doesNotContain(
              "zaszyfrowanyklucz42",
              "Dostęp do kopii",
              "Diagnoza",
              "Oś czasu",
              "Szczegóły ukryte",
              "aria-label=\"Sekcje\"");
      assertThat(mvc.get().uri(location + "/vulnerabilities").with(outsider))
          .hasRedirectedUrl(location);
      assertThat(mvc.get().uri(location + "/remediation").with(outsider))
          .hasRedirectedUrl(location);
      assertThat(mvc.get().uri(location)).bodyText().contains("aria-label=\"Sekcje\"");
      assertThat(mvc.get().uri("/incidents?q=zaszyfrowanyklucz42").with(outsider))
          .bodyText()
          .doesNotContain("Wyciek kluczy w repozytorium");
      assertThat(mvc.get().uri("/incidents?q=wycieku").with(outsider))
          .bodyText()
          .contains("Wyciek kluczy w repozytorium");

      assertThat(
              mvc.post()
                  .uri(location)
                  .with(csrf())
                  .params(
                      form(
                          Map.of(
                              "title",
                              "Wyciek kluczy w repozytorium",
                              "summary",
                              "Jawne podsumowanie wycieku.",
                              "description",
                              "Klucz zaszyfrowanyklucz42 trafił do historii.",
                              "severity",
                              "HIGH",
                              "detectedOn",
                              YEAR + "-12-09",
                              "detectedTime",
                              "09:30"))))
          .hasRedirectedUrl(location);
      assertThat(mvc.get().uri(location).with(outsider))
          .bodyText()
          .contains("zaszyfrowanyklucz42")
          .doesNotContain("Szczegóły ukryte");
    }

    @Test
    void otherOrganizationsAreOffLimits() {
      assertThat(mvc.get().uri("/incidents/" + PHISHING))
          .hasStatusOk()
          .bodyText()
          .doesNotContain("Zmień status", "/edit\"");
      assertThat(mvc.get().uri("/incidents/" + PHISHING + "/edit")).hasStatus(403);
      assertThat(
              mvc.post()
                  .uri("/incidents/" + PHISHING + "/status")
                  .with(csrf())
                  .param("status", "RESOLVED"))
          .hasStatus(403);
      assertThat(
              mvc.post()
                  .uri("/incidents")
                  .with(csrf())
                  .params(
                      form(
                          Map.of(
                              "target",
                              "or1/ops",
                              "title",
                              "Obcy incydent",
                              "severity",
                              "LOW",
                              "detectedOn",
                              YEAR + "-01-01",
                              "detectedTime",
                              "00:00"))))
          .hasStatus(403);
      assertThat(
              mvc.post()
                  .uri("/orgs/acme/groups")
                  .with(csrf())
                  .param("slug", "x1")
                  .param("name", "X"))
          .hasStatus(403);
      assertThat(mvc.get().uri("/orgs/or1/members")).hasStatus(403);
    }

    @Test
    void teamIsVisibleButOnlyManagersChangeIt() {
      assertThat(mvc.get().uri("/orgs/acme/members"))
          .bodyText()
          .contains("Anna Analityk", "Analityk")
          .doesNotContain("Dodaj do zespołu", ANALYST);
      assertThat(mvc.get().uri("/orgs/acme/groups"))
          .bodyText()
          .doesNotContain("Nowa grupa</button>");
    }

    @Test
    void adminIsForbiddenForNonAdmin() {
      for (String url :
          List.of(
              "/admin/reserved-slugs?slug=bank",
              "/admin/reserved-slugs/bank/release",
              "/admin/categories?slug=nowa&name=Nowa",
              "/admin/categories/rce?name=Zmiana",
              "/admin/categories/recon/delete",
              "/admin/users/1/enabled?enabled=false",
              "/orgs/acme/verified?verified=false")) {
        assertThat(mvc.post().uri(url).with(csrf())).hasStatus(403);
      }
      assertThat(mvc.get().uri("/admin")).hasStatus(403);
      assertThat(mvc.get().uri("/admin/categories")).hasStatus(403);
      assertThat(mvc.get().uri("/taxonomy"))
          .bodyText()
          .contains("Wyciek danych", "Ransomware")
          .doesNotContain("Edytuj kategorie");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/informants", "/informants/INF-0193", "/orgs/acme/informants/new"})
    void informantsAreForbiddenForNonAdmin(String url) {
      assertThat(mvc.get().uri(url)).hasStatus(403);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/", "/orgs/acme", "/orgs/or1", "/incidents", "/projects/or1/portal"})
    void informantsAreNotLinkedForNonAdmin(String url) {
      assertThat(mvc.get().uri(url))
          .hasStatusOk()
          .bodyText()
          .doesNotContain("href=\"/informants", "/informants/new", "id=\"infs-h\"");
    }
  }

  /** Zgłaszający OR1: tworzy i poprawia własne szkice, ale ich nie publikuje. */
  @Nested
  @WithMockUser(username = REPORTER)
  class Or1Reporter {

    @Test
    void reportsAndEditsOwnDraftButCannotPublish() {
      MvcTestResult created =
          mvc.post()
              .uri("/incidents")
              .with(csrf())
              .params(
                  form(
                      Map.of(
                          "target",
                          "or1/ops",
                          "title",
                          "Zgubiony laptop z dostępem do portalu",
                          "severity",
                          "MEDIUM",
                          "detectedOn",
                          YEAR + "-12-08",
                          "detectedTime",
                          "10:00")))
              .exchange();
      String location = created.getResponse().getRedirectedUrl();
      assertThat(location).startsWith("/incidents/INC-OR1-OPS-" + YEAR + "-");

      assertThat(mvc.get().uri(location))
          .bodyText()
          .contains("Edytuj", "Usuń szkic", "Zenon Zgłaszający")
          .doesNotContain("Zmień status");
      assertThat(mvc.get().uri(location + "/edit")).hasStatusOk();
      assertThat(mvc.post().uri(location + "/status").with(csrf()).param("status", "PUBLISHED"))
          .hasStatus(403);
      assertThat(mvc.post().uri(location + "/delete").with(csrf())).hasRedirectedUrl("/incidents");
    }

    @Test
    void cannotSeeOtherOrganizationsDraftsNorEditPublished() {
      assertThat(mvc.get().uri("/incidents/" + DRAFT)).hasStatus(404);
      assertThat(mvc.get().uri("/incidents/" + PHISHING + "/edit")).hasStatus(403);
      assertThat(
              mvc.post()
                  .uri("/incidents/" + PHISHING + "/vulnerabilities")
                  .with(csrf())
                  .param("reference", "CWE-79"))
          .hasStatus(403);
    }
  }

  /** Zarządca MEDX: grupy i zespół organizacji. */
  @Nested
  @WithMockUser(username = MANAGER)
  class MedxManager {

    @Test
    void followsOrganizationGetsNotifiedAndUnsubscribesByEmailLink() {
      assertThat(mvc.post().uri("/orgs/acme/subscribe").with(csrf()))
          .hasRedirectedUrl("/orgs/acme");
      assertThat(mvc.get().uri("/orgs/acme")).bodyText().contains("Subskrybujesz");
      assertThat(mvc.get().uri("/account/subscriptions"))
          .bodyText()
          .contains("Organizacja", "href=\"/orgs/acme\"", "Wszystkie ważności");

      AppUser analyst = users.findByEmail(ANALYST).orElseThrow();
      Incident incident =
          incidentService.create(
              "acme",
              "web",
              new IncidentDetails(
                  "Powiadomienie o nowym incydencie",
                  null,
                  null,
                  null,
                  null,
                  null,
                  Severity.HIGH,
                  null,
                  Instant.now(),
                  null,
                  Set.of()),
              analyst);
      incidentService.changeStatus(
          IncidentId.parse(incident.getPublicId()), IncidentStatus.PUBLISHED, analyst);

      assertThat(mvc.get().uri("/account/notifications"))
          .bodyText()
          .contains("Nowy incydent: Opublikowany", "Powiadomienie o nowym incydencie")
          .contains("Oznacz wszystkie jako przeczytane");
      AppUser manager = users.findByEmail(MANAGER).orElseThrow();
      long notificationId =
          notificationRepository
              .findByUserIdOrderByCreatedAtDescIdDesc(manager.getId(), Pageable.ofSize(1))
              .getContent()
              .getFirst()
              .getId();
      assertThat(mvc.get().uri("/account/notifications/" + notificationId))
          .hasRedirectedUrl("/incidents/" + incident.getPublicId());
      assertThat(mvc.post().uri("/account/notifications/read-all").with(csrf()))
          .hasRedirectedUrl("/account/notifications");

      String token =
          subscriptionRepository.findByUserIdOrderByCreatedAtDesc(manager.getId()).stream()
              .filter(s -> s.getTargetType() == SubscriptionTarget.ORGANIZATION)
              .findFirst()
              .orElseThrow()
              .getUnsubscribeToken();
      assertThat(mvc.get().uri("/unsubscribe?token=" + token))
          .bodyText()
          .contains("Wypisać się?", "ACME");
      assertThat(mvc.get().uri("/orgs/acme")).bodyText().contains("Subskrybujesz");
      assertThat(mvc.post().uri("/unsubscribe").param("token", token))
          .bodyText()
          .contains("Wypisano", "ACME");
      assertThat(mvc.get().uri("/orgs/acme")).bodyText().doesNotContain("Subskrybujesz");
    }

    @Test
    void followsAndUnfollowsProjectGroupAndIncident() {
      for (String url :
          List.of("/projects/acme/shop", "/orgs/acme/groups/web", "/incidents/" + LOG4SHELL)) {
        assertThat(mvc.post().uri(url + "/subscribe").with(csrf())).hasRedirectedUrl(url);
        assertThat(mvc.get().uri(url)).bodyText().contains("action=\"" + url + "/unsubscribe\"");
      }
      assertThat(mvc.get().uri("/account/subscriptions"))
          .bodyText()
          .contains("Projekt", "Grupa incydentów", "Incydent", LOG4SHELL);
      for (String url :
          List.of("/projects/acme/shop", "/orgs/acme/groups/web", "/incidents/" + LOG4SHELL)) {
        assertThat(mvc.post().uri(url + "/unsubscribe").with(csrf())).hasRedirectedUrl(url);
      }
      assertThat(mvc.get().uri("/account/subscriptions"))
          .bodyText()
          .contains("Nic jeszcze nie subskrybujesz");
    }

    @Test
    void cannotFollowSomeoneElsesDraftOrTouchOtherSubscriptions() {
      assertThat(mvc.post().uri("/incidents/" + DRAFT + "/subscribe").with(csrf())).hasStatus(404);
      AppUser analyst = users.findByEmail(ANALYST).orElseThrow();
      long foreign =
          subscriptionService
              .follow(
                  analyst, SubscriptionTarget.ORGANIZATION, organizationService.get("kdr").getId())
              .getId();
      assertThat(mvc.post().uri("/account/subscriptions/" + foreign + "/remove").with(csrf()))
          .hasStatus(404);
    }

    @Test
    void groupCanBeCreatedButNotWithReservedFormat() {
      assertThat(mvc.get().uri("/orgs/medx/groups")).bodyText().contains("Nowa grupa</button>");
      assertThat(
              mvc.post()
                  .uri("/orgs/medx/groups")
                  .with(csrf())
                  .param("slug", "LAB")
                  .param("name", "Laboratorium"))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl("/orgs/medx/groups/lab");
      assertThat(
              mvc.post()
                  .uri("/orgs/medx/groups")
                  .with(csrf())
                  .param("slug", "lab-2")
                  .param("name", "Z myślnikiem"))
          .hasStatus3xxRedirection()
          .flash()
          .containsKey("flashError");
    }

    @Test
    void managesTeam() {
      assertThat(
              mvc.post()
                  .uri("/orgs/medx/members")
                  .with(csrf())
                  .param("email", "Analityk@Incydentariusz.local")
                  .param("role", "ANALYST"))
          .hasRedirectedUrl("/orgs/medx/members");
      assertThat(mvc.get().uri("/orgs/medx/members"))
          .bodyText()
          .contains("Dodaj do zespołu", "Anna Analityk", ANALYST);
      assertThat(
              mvc.post()
                  .uri("/orgs/medx/members")
                  .with(csrf())
                  .param("email", "nikt@example.test")
                  .param("role", "REPORTER"))
          .flash()
          .containsKey("flashError");
    }
  }

  /** Od potwierdzonego konta do opublikowanego incydentu we własnej organizacji. */
  @Test
  void confirmedAccountFoundsOrganizationAndPublishesIncident() {
    AppUser founder = confirmed("zalozyciel@example.test");
    RequestPostProcessor as = user(founder.getEmail()).roles("READER");
    assertThat(mvc.get().uri("/orgs")).bodyText().doesNotContain("id=\"new-org\"");
    assertThat(mvc.get().uri("/orgs").with(as)).bodyText().contains("id=\"new-org\"");

    assertThat(post("/orgs", as, Map.of("slug", "kdr", "name", "Podróbka")))
        .hasRedirectedUrl("/orgs")
        .flash()
        .containsKey("flashError");
    assertThat(
            post("/orgs", as, Map.of("slug", "zlaorg", "name", "Zła", "website", "javascript:x")))
        .flash()
        .containsKey("flashError");
    assertThat(mvc.get().uri("/orgs/zlaorg")).hasStatus(404);
    assertThat(post("/orgs", as, Map.of("slug", "NOWA", "name", "Nowa <b>firma</b>")))
        .hasRedirectedUrl("/orgs/nowa/groups");
    assertThat(mvc.get().uri("/incidents/new").with(as))
        .bodyText()
        .contains("nie ma jeszcze grupy incydentów");

    assertThat(post("/orgs/nowa/groups", as, Map.of("slug", "web", "name", "WWW")))
        .hasRedirectedUrl("/orgs/nowa/groups/web");
    assertThat(post("/orgs/nowa/projects", as, Map.of("slug", "sklep", "name", "Sklep")))
        .hasRedirectedUrl("/projects/nowa/sklep");
    assertThat(post("/projects/nowa/sklep", as, Map.of("name", "Sklep internetowy")))
        .hasRedirectedUrl("/projects/nowa/sklep");
    assertThat(post("/orgs/nowa", as, Map.of("name", "Nowa firma", "description", "Opis firmy")))
        .hasRedirectedUrl("/orgs/nowa");
    assertThat(mvc.get().uri("/orgs/nowa").with(as))
        .bodyText()
        .contains("Nowa firma", "Opis firmy", "Sklep internetowy", "id=\"edit-org\"")
        .doesNotContain("Oznacz jako zweryfikowaną");
    assertThat(mvc.get().uri("/projects/nowa/sklep").with(as))
        .bodyText()
        .contains("id=\"edit-project\"");

    String incident =
        post(
                "/incidents",
                as,
                Map.of(
                    "target",
                    "nowa/web",
                    "title",
                    "Pierwszy incydent",
                    "severity",
                    "LOW",
                    "detectedOn",
                    "2026-12-01",
                    "detectedTime",
                    "10:00"))
            .getMvcResult()
            .getResponse()
            .getRedirectedUrl();
    assertThat(incident).startsWith("/incidents/INC-NOWA-WEB-");
    post(incident + "/status", as, Map.of("status", "PUBLISHED"));
    assertThat(mvc.get().uri(incident)).hasStatusOk().bodyText().contains("Pierwszy incydent");

    // Cudze konto i gość nie zmienią organizacji ani jej projektów.
    RequestPostProcessor stranger = user(confirmed("obcy@example.test").getEmail()).roles("READER");
    for (String url : List.of("/orgs/nowa", "/orgs/nowa/projects?slug=x", "/projects/nowa/sklep")) {
      assertThat(post(url, stranger, Map.of("name", "Przejęta"))).hasStatus(403);
      assertThat(mvc.post().uri(url).with(csrf()).param("name", "Przejęta"))
          .hasStatus3xxRedirection()
          .redirectedUrl()
          .endsWith("/login");
    }
    // Zarządca nie nadaje sobie weryfikacji.
    assertThat(post("/orgs/nowa/verified", as, Map.of("verified", "true"))).hasStatus(403);
    assertThat(organizationService.get("nowa").isVerified()).isFalse();
  }

  @Test
  void disabledAdministratorLosesRunningSession() {
    AppUser second = confirmed("drugi-admin@example.test");
    second.makeAdministrator();
    users.save(second);
    RequestPostProcessor as = user(second.getEmail()).roles("ADMIN");
    assertThat(mvc.get().uri("/admin").with(as)).hasStatusOk();

    RequestPostProcessor admin = user(ADMIN).roles("ADMIN");
    assertThat(
            post("/admin/users/" + second.getId() + "/enabled", admin, Map.of("enabled", "false")))
        .hasRedirectedUrl("/admin");
    assertThat(mvc.get().uri("/admin").with(as))
        .hasStatus3xxRedirection()
        .redirectedUrl()
        .endsWith("/login");
    assertThat(mvc.get().uri("/").with(as)).hasStatusOk().bodyText().contains("Załóż konto");

    post("/admin/users/" + second.getId() + "/enabled", admin, Map.of("enabled", "true"));
    assertThat(mvc.get().uri("/admin").with(as)).hasStatusOk();
  }

  private AppUser confirmed(String email) {
    AppUser account =
        new AppUser(
            email, "Konto testowe", pl.koder95.incydentariusz.user.Role.READER, Instant.now());
    account.verifyEmail(Instant.now());
    account.acceptTerms(LegalProperties.BUILT_IN_TERMS, Instant.now());
    return users.save(account);
  }

  /** Osoby spoza zespołów; sesja bez istniejącego konta kończy się wylogowaniem (R-LAW-4). */
  @BeforeEach
  void outsidersHaveAccounts() {
    for (String email : List.of("ktos@example.test", "czytelnik@example.test")) {
      if (users.findByEmail(email).isEmpty()) {
        confirmed(email);
      }
    }
  }

  private MvcTestResult post(String url, RequestPostProcessor as, Map<String, String> params) {
    return mvc.post().uri(url).with(as).with(csrf()).params(form(params)).exchange();
  }

  /** Scenariusz 8: wspólna checklista z akcją i „Moje zadania”, niewidoczne poza zespołem. */
  @Test
  void teamTaskGoesFromManagerToChecklist() throws Exception {
    AppUser boss = confirmed("szef-zadan@example.test");
    AppUser first = confirmed("pierwsza-zadan@example.test");
    AppUser second = confirmed("druga-zadan@example.test");
    AppUser unassigned = confirmed("wolna-zadan@example.test");
    organizationService.create("zadaniowo", "Zadaniowo", boss);
    organizationService.createGroup("zadaniowo", "web", "Web", null);
    for (AppUser analyst : List.of(first, second, unassigned)) {
      membershipService.add("zadaniowo", analyst.getEmail(), MemberRole.ANALYST);
    }
    IncidentId id =
        incidentService
            .create(
                "zadaniowo",
                "web",
                new IncidentDetails(
                    "Incydent z zadaniem",
                    "Opis",
                    null,
                    Severity.HIGH,
                    null,
                    Instant.now(),
                    null,
                    Set.of()),
                first)
            .getIncidentId();
    incidentService.changeStatus(id, IncidentStatus.PUBLISHED, first);
    String incident = "/incidents/" + id.format();
    String panel = "/orgs/zadaniowo/tasks";
    RequestPostProcessor manager = user(boss.getEmail());
    RequestPostProcessor analyst = user(first.getEmail());

    // Zadanie z akcją tworzy tylko zarządca, a za niska rola wraca do formularza z treścią.
    var task = new org.springframework.util.LinkedMultiValueMap<String, String>();
    task.add("name", "Analiza <wstępna>");
    task.add("role", "REPORTER");
    task.addAll("stepId", List.of("", "", ""));
    task.addAll("stepText", List.of("Zbierz-tajne-logi", "", "Zacznij analizę"));
    task.addAll("stepAction", List.of("", "", "INVESTIGATE"));
    task.addAll("assignee", List.of(first.getId().toString(), second.getId().toString()));
    assertThat(mvc.post().uri(panel).with(manager).with(csrf()).params(task))
        .hasStatusOk()
        .bodyText()
        .contains("co najmniej roli", "Zbierz-tajne-logi");
    task.set("role", "ANALYST");
    assertThat(mvc.post().uri(panel).with(analyst).with(csrf()).params(task)).hasStatus(403);
    assertThat(mvc.post().uri(panel).with(manager).with(csrf()).params(task))
        .hasRedirectedUrl(panel);
    String list = page(panel, manager);
    assertThat(list).contains("Analiza &lt;wstępna&gt;", "zmieni status na: W analizie");
    String edit = list.replaceAll("(?s).*?href=\"(" + panel + "/\\d+)\".*", "$1");
    assertThat(page(edit, manager)).contains("Zacznij analizę");
    assertThat(page(panel, analyst)).contains("Zbierz-tajne-logi").doesNotContain("Archiwizuj");
    assertThat(mvc.get().uri(edit).with(analyst)).hasStatus(403);
    assertThat(post(edit + "/archive", analyst, Map.of("archived", "true"))).hasStatus(403);

    // Skutek widać przed odhaczeniem; bez CWE reguła odmawia.
    String mine = page("/account/tasks", analyst);
    assertThat(mine)
        .contains("Incydent z zadaniem", "Zbierz-tajne-logi", "zmieni status na: W analizie");
    assertThat(page("/", analyst)).contains("href=\"/account/tasks\"");
    List<String> steps =
        java.util.regex.Pattern.compile("action=\"(" + incident + "/tasks/\\d+)\"")
            .matcher(mine)
            .results()
            .map(m -> m.group(1))
            .toList();
    assertThat(steps).hasSize(2);
    Map<String, String> check =
        Map.of("checked", "true", "version", "INVESTIGATE/", "mine", "true", "org", "zadaniowo");
    assertThat(post(steps.get(1), analyst, check))
        .hasRedirectedUrl("/account/tasks?org=zadaniowo")
        .flash()
        .extractingByKey("flashError")
        .asString()
        .contains("CWE");
    assertThat(incidentService.get(id).getStatus()).isEqualTo(IncidentStatus.PUBLISHED);
    remediationService.link(id, "CWE-79", RemediationStatus.SUSPECTED, null, null, null);
    assertThat(post(steps.get(1), analyst, check)).flash().containsKey("flash");
    assertThat(incidentService.get(id).getStatus()).isEqualTo(IncidentStatus.INVESTIGATING);

    // Druga przypisana osoba widzi odhaczony krok, ale już nie w „Moich zadaniach”.
    RequestPostProcessor colleague = user(second.getEmail());
    assertThat(page(incident, colleague)).contains("1 z 2", "Odhaczone:", "Cofnij");
    assertThat(page("/account/tasks", colleague))
        .contains("Zbierz-tajne-logi")
        .doesNotContain("Zacznij analizę");
    Map<String, String> plain = Map.of("checked", "true", "version", "/");
    RequestPostProcessor free = user(unassigned.getEmail());
    assertThat(page(incident, free)).contains("Zbierz-tajne-logi").doesNotContain(steps.get(0));
    assertThat(page("/account/tasks", free)).doesNotContain("Zbierz-tajne-logi");
    assertThat(post(steps.get(0), free, plain)).hasStatus(403);

    // Poza zespołem zadania nie istnieją.
    for (RequestPostProcessor as : List.of(anonymous(), user(MANAGER), user(ANALYST))) {
      for (String url :
          List.of(incident, "/orgs/zadaniowo", "/feeds/incidents.atom", "/api/v1" + incident)) {
        assertThat(mvc.get().uri(url).with(as))
            .hasStatusOk()
            .bodyText()
            .doesNotContain("Zbierz-tajne-logi", "Analiza &lt;", "checklists", panel);
      }
    }
    for (String url : List.of(panel, edit, "/account/tasks")) {
      assertThat(mvc.get().uri(url).with(anonymous()))
          .hasStatus3xxRedirection()
          .redirectedUrl()
          .endsWith("/login");
    }
    for (String url : List.of(panel, edit, panel + "/999999", panel + "/new")) {
      assertThat(mvc.get().uri(url).with(user(ANALYST))).hasStatus(403);
    }
    assertThat(post(steps.get(0), user(ANALYST), plain)).hasStatus(403);
    assertThat(post("/incidents/" + DRAFT + "/tasks/1", user(MANAGER), plain)).hasStatus(404);

    // Osoba usunięta z zespołu traci zadania razem z pozycją w menu.
    membershipService.remove("zadaniowo", second.getId());
    assertThat(page("/account/tasks", colleague))
        .contains("Nie masz przypisanych zadań")
        .doesNotContain("Zbierz-tajne-logi");
    assertThat(page("/", colleague)).doesNotContain("href=\"/account/tasks\"");
    assertThat(post(steps.get(0), colleague, plain)).hasStatus(403);
  }

  /** Rejestracja informatora w centrali: grupa INF, numer i token, organizacje, zgłaszanie. */
  @Test
  void administratorRegistersInformant() throws Exception {
    AppUser boss = confirmed("operator@example.test");
    organizationService.create("operat", "Operator", boss);
    organizationService.create("gmina", "Gmina", boss);
    organizationService.createGroup("gmina", "web", "Web", null);
    RequestPostProcessor admin = user(ADMIN).roles("ADMIN");
    RequestPostProcessor manager = user(boss.getEmail());
    String wizard = "/orgs/operat/informants";
    Map<String, String> data = Map.of("name", "Instancja <1>", "baseUrl", "https://inf.example/");

    // Zarządca nie zajmie slugu INF ani nie zarejestruje informatora.
    assertThat(post("/orgs/operat/groups", manager, Map.of("slug", "INF", "name", "x")))
        .flash()
        .containsKey("flashError");
    assertThat(post(wizard + "/group", manager, Map.of())).hasStatus(403);
    assertThat(post(wizard, manager, data)).hasStatus(403);

    assertThat(page(wizard + "/new", admin)).contains("Utwórz grupę INF").doesNotContain("i-url");
    assertThat(post(wizard, admin, data)).hasStatusOk().bodyText().contains("nie ma grupy INF");
    assertThat(post(wizard + "/group", admin, Map.of())).hasRedirectedUrl(wizard + "/new");
    assertThat(page(wizard + "/new", admin)).contains("i-url").doesNotContain("pula KDR");
    assertThat(post(wizard, admin, Map.of("name", "Zostaje", "baseUrl", "http://inf.example")))
        .hasStatusOk()
        .bodyText()
        .contains("Zostaje", "https://");
    assertThat(
            post(wizard, admin, Map.of("name", "x", "baseUrl", "https://x.example", "number", "3")))
        .hasStatusOk()
        .bodyText()
        .contains("zarezerwowane dla informatorów organizacji KDR");

    MvcTestResult registered = post(wizard, admin, data);
    String informant = registered.getResponse().getRedirectedUrl();
    assertThat(informant).matches("/informants/INF-00\\d\\d");
    String token = (String) registered.getMvcResult().getFlashMap().get("issuedToken");
    assertThat(token).startsWith("inf_");
    assertThat(mvc.get().uri(informant).with(admin).flashAttr("issuedToken", token))
        .bodyText()
        .contains(token);
    assertThat(page(informant, admin))
        .contains("Instancja &lt;1&gt;", "https://inf.example\"", "Oczekuje")
        .doesNotContain("inf_", "Token dostępu");
    assertThat(post(informant + "/status", admin, Map.of("active", "true")))
        .hasRedirectedUrl(informant);
    assertThat(informantService.authenticate(token)).isPresent();
    assertThat(post(informant + "/token/revoke", admin, Map.of())).hasRedirectedUrl(informant);
    assertThat(informantService.authenticate(token)).isEmpty();
    assertThat(page(informant, admin)).contains("Unieważniony", "Zawieś");
    assertThat(post(informant + "/token", admin, Map.of())).flash().containsKey("issuedToken");

    assertThat(post(informant + "/organizations", admin, Map.of("organization", "acme")))
        .flash()
        .extractingByKey("flashError")
        .asString()
        .contains("ma już incydenty");
    assertThat(page("/incidents/new", manager)).contains("INC-GMINA-WEB-");
    assertThat(post(informant + "/organizations", admin, Map.of("organization", "gmina")))
        .flash()
        .containsKey("flash");
    String code = informant.substring("/informants/".length());
    assertThat(page("/informants", admin)).contains(code, "GMINA");
    assertThat(page("/orgs/gmina", admin)).contains("prowadzona przez " + code);
    assertThat(page("/orgs/operat", admin)).contains(informant);
    // Zespół może zgłosić incydent instancji, która go prowadzi, ale nie wie której (R-FED-8).
    assertThat(page("/incidents/new", manager))
        .contains("prowadzi inna instancja serwisu: Gmina", "(inna instancja)")
        .doesNotContain(code);
    String requests = "/incidents/requests";
    assertThat(page("/incidents", manager)).doesNotContain(requests);
    Map<String, String> incident =
        Map.of(
            "target",
            "gmina/web",
            "title",
            "Zgłoszenie <b>zdalne</b>",
            "severity",
            "LOW",
            "detectedOn",
            YEAR + "-12-07",
            "detectedTime",
            "08:15",
            "description",
            "Tajny opis zgłoszenia");
    assertThat(post("/incidents", manager, incident)).hasRedirectedUrl(requests);
    assertThat(page("/incidents", manager)).contains(requests);
    String waiting = page(requests, manager);
    assertThat(waiting)
        .contains("Oczekuje", "Zgłoszenie &lt;b&gt;zdalne&lt;/b&gt;", "Wycofaj")
        .doesNotContain("Zgłoszenie <b>", code);
    Matcher link = Pattern.compile(requests + "/([0-9a-f-]{36})/remove").matcher(waiting);
    assertThat(link.find()).isTrue();
    String request = link.group(1);
    // Obca osoba nie widzi zgłoszenia ani go nie wycofa, a gość musi się zalogować.
    RequestPostProcessor alien = user(ANALYST);
    assertThat(page(requests, alien)).doesNotContain("zdalne");
    assertThat(post("/incidents", alien, incident)).hasStatus(403);
    assertThat(post(requests + "/" + request + "/remove", alien, Map.of())).hasStatus(404);
    assertThat(mvc.get().uri(requests).with(anonymous())).hasStatus3xxRedirection();
    assertThat(mvc.get().uri("/incidents/new?request=" + request).with(manager)).hasStatus(404);
    jdbcTemplate.update(
        "update incident_request set state = 'REFUSED', note = 'Zła <grupa>' where id = ?::uuid",
        request);
    assertThat(page(requests, manager)).contains("Odrzucone", "Zła &lt;grupa&gt;", "Popraw");
    assertThat(mvc.get().uri("/incidents/new?request=" + request).with(alien)).hasStatus(404);
    assertThat(page("/incidents/new?request=" + request, manager))
        .contains("Tajny opis zgłoszenia", "name=\"request\" value=\"" + request + "\"");
    Map<String, String> corrected = new HashMap<>(incident);
    corrected.put("request", request);
    corrected.put("title", "Poprawione");
    assertThat(post("/incidents", alien, corrected)).hasStatus(403);
    assertThat(post("/incidents", manager, corrected)).hasRedirectedUrl(requests);
    assertThat(page(requests, manager)).contains("Poprawione").doesNotContain("Zła", request);
    for (RequestPostProcessor as : List.of(manager, anonymous())) {
      for (String url : List.of("/", "/orgs", "/orgs/gmina", "/orgs/operat")) {
        assertThat(page(url, as)).doesNotContain(code, "prowadzona przez", "/informants");
      }
    }
    for (String action : List.of("", "/status", "/token", "/token/revoke", "/organizations")) {
      assertThat(
              post(
                  informant + action,
                  manager,
                  Map.of("name", "x", "baseUrl", "x", "active", "true", "organization", "operat")))
          .hasStatus(403);
    }
    assertThat(post(informant + "/organizations/gmina/remove", manager, Map.of())).hasStatus(403);
    assertThat(post(informant + "/organizations/gmina/remove", admin, Map.of()))
        .hasRedirectedUrl(informant);
    assertThat(page("/incidents/new", manager)).contains("INC-GMINA-WEB-");
    for (String url : List.of("/informants/INF-9999", "/informants/bzdura")) {
      assertThat(mvc.get().uri(url).with(admin)).hasStatus(404);
    }
  }

  private String page(String url, RequestPostProcessor as) throws Exception {
    MvcTestResult result = mvc.get().uri(url).with(as).exchange();
    assertThat(result).hasStatusOk();
    return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
  }

  /** Zgłoszenie bez konta, decyzja administracji i blokada niewidoczna z zewnątrz (R-LAW-6, 7). */
  @Test
  void reportedIncidentIsBlockedForEveryoneOutsideTheTeam() throws Exception {
    RequestPostProcessor admin = user(ADMIN).roles("ADMIN");
    RequestPostProcessor analyst = user(ANALYST).roles("READER");
    RequestPostProcessor outsider = user("ktos@example.test").roles("READER");
    IncidentId id =
        incidentService
            .create(
                "acme",
                "web",
                new IncidentDetails(
                    "Zgłoszony-tytuł",
                    "Podsumowanie",
                    "Nazwisko-ofiary",
                    Severity.LOW,
                    null,
                    Instant.now(),
                    null,
                    Set.of()),
                users.findByEmail(ANALYST).orElseThrow())
            .getIncidentId();
    incidentService.changeStatus(id, IncidentStatus.PUBLISHED, null);
    String page = "/incidents/" + id.format();
    assertThat(page(page, anonymous()))
        .contains("/report?address=" + page)
        .doesNotContain("Moderacja", "/admin/incidents");

    Map<String, String> form =
        Map.of(
            "address",
            page,
            "reason",
            "PERSONAL_DATA",
            "explanation",
            "W opisie jest <b>nazwisko</b> ofiary.",
            "name",
            "Jan Zgłaszający",
            "email",
            "jan@zglaszajacy.test");
    assertThat(post("/report", anonymous(), form))
        .hasStatusOk()
        .bodyText()
        .contains("Potwierdź, że zgłoszenie jest prawdziwe", "&lt;b&gt;nazwisko");
    var complete = new java.util.HashMap<>(form);
    complete.put("goodFaith", "true");
    assertThat(post("/report", anonymous(), complete))
        .hasRedirectedUrl("/report")
        .flash()
        .containsKey("flash");

    assertThat(mvc.get().uri("/admin/reports").with(analyst)).hasStatus(403);
    assertThat(page("/admin/reports", admin))
        .contains("&lt;b&gt;nazwisko", "jan@zglaszajacy.test", "Zablokuj incydent");
    long number =
        jdbcTemplate.queryForObject(
            "select max(id) from content_report where path = ?", Long.class, page);
    Map<String, String> decision =
        Map.of("decision", "BLOCKED", "justification", "Dane-osobowe bez podstawy prawnej.");
    assertThat(post("/admin/reports/" + number, analyst, decision)).hasStatus(403);
    assertThat(post(page.replace("/inc", "/admin/inc") + "/block", analyst, decision))
        .hasStatus(403);
    assertThat(mvc.get().uri(page).with(anonymous())).hasStatusOk();
    assertThat(post("/admin/reports/" + number, admin, decision))
        .hasRedirectedUrl("/admin/reports")
        .flash()
        .containsKey("flash");

    for (RequestPostProcessor as : List.of(anonymous(), outsider)) {
      for (String url : List.of(page, page + "/vulnerabilities", page + "/remediation")) {
        assertThat(mvc.get().uri(url).with(as)).hasStatus(404);
      }
      for (String url :
          List.of("/", "/incidents?org=acme", "/orgs/acme", "/incidents?q=Zgłoszony")) {
        assertThat(page(url, as)).doesNotContain("Zgłoszony-tytuł", id.format());
      }
    }
    assertThat(mvc.get().uri("/api/v1" + page).with(anonymous())).hasStatus(404);
    for (String url : List.of("/api/v1/incidents?org=acme", "/feeds/incidents.atom?org=acme")) {
      assertThat(page(url, anonymous())).doesNotContain(id.format());
    }
    assertThat(page(page, analyst))
        .contains("Incydent zablokowany przez administrację", "Dane-osobowe bez podstawy")
        .doesNotContain("/admin/incidents", "jan@zglaszajacy.test");
    assertThat(page("/orgs/acme", analyst))
        .contains("Zablokowane przez administrację", id.format());
    assertThat(page("/admin/reports", admin)).contains("Zablokowano incydent", id.format());

    // Usunięcie treści i zdjęcie blokady.
    String actions = "/admin" + page;
    Map<String, String> erase =
        Map.of("fields", "DESCRIPTION", "justification", "Usunięto dane osobowe.");
    assertThat(post(actions + "/erase", analyst, erase)).hasStatus(403);
    assertThat(post(actions + "/erase", admin, erase)).hasRedirectedUrl(page);
    assertThat(page(page, analyst))
        .contains("Administracja usunęła treść: opis")
        .doesNotContain("Nazwisko-ofiary");
    assertThat(post(actions + "/unblock", analyst, decision)).hasStatus(403);
    assertThat(post(actions + "/unblock", admin, decision)).hasRedirectedUrl(page);
    assertThat(page(page, anonymous()))
        .doesNotContain("Nazwisko-ofiary", "Administracja usunęła", "Incydent zablokowany");
  }

  /** Konto bez zespołu: czyta, subskrybuje, ale nie zgłasza. */
  @Nested
  @WithMockUser(username = "czytelnik@example.test")
  class Reader {

    @Test
    void reportFormExplainsTeamMembership() {
      assertThat(mvc.get().uri("/incidents/new"))
          .hasStatusOk()
          .bodyText()
          .contains("Nie należysz do zespołu żadnej organizacji")
          .doesNotContain("Zapisz szkic");
    }
  }

  /** Właściciel serwisu: bez klucza dostępu po samym haśle nie ma żadnych uprawnień. */
  @Nested
  class OwnerSecondFactor {

    static final String OWNER = "kontakt@koder95.pl";

    private RequestPostProcessor owner(String... factors) {
      List<GrantedAuthority> authorities = new ArrayList<>();
      authorities.add(new SimpleGrantedAuthority("ROLE_ADMIN"));
      for (String factor : factors) {
        authorities.add(FactorGrantedAuthority.fromAuthority(factor));
      }
      return user(OWNER).authorities(authorities);
    }

    @Test
    void passwordAloneLeadsToPasskeyStep() {
      RequestPostProcessor halfway = owner(PASSWORD_AUTHORITY);
      assertThat(mvc.get().uri("/admin").with(halfway))
          .hasStatus3xxRedirection()
          .redirectedUrl()
          .contains("/login");
      assertThat(mvc.get().uri("/login").with(halfway)).hasRedirectedUrl("/login/passkey");
      assertThat(mvc.get().uri("/login/passkey").with(halfway))
          .hasStatusOk()
          .bodyText()
          .contains("Dodaj klucz dostępu", OWNER, "/js/passkeys.js", "Anuluj i wyloguj");
      assertThat(mvc.get().uri("/orgs/acme/members").with(halfway)).hasStatus(403);
      assertThat(mvc.get().uri("/incidents/" + DRAFT).with(halfway)).hasStatus(404);
    }

    @Test
    void firstPasskeyCanBeRegisteredAfterPassword() {
      assertThat(
              mvc.post()
                  .uri("/webauthn/register/options")
                  .with(owner(PASSWORD_AUTHORITY))
                  .with(csrf()))
          .hasStatusOk()
          .bodyText()
          .contains("\"challenge\"", "\"rp\"", "Incydentariusz");
    }

    @Test
    void bothFactorsGiveFullAccess() {
      RequestPostProcessor full = owner(PASSWORD_AUTHORITY, WEBAUTHN_AUTHORITY);
      assertThat(mvc.get().uri("/admin").with(full)).hasStatusOk();
      assertThat(mvc.get().uri("/orgs/acme/members").with(full)).hasStatusOk();
      assertThat(mvc.get().uri("/login/passkey").with(full)).hasRedirectedUrl("/");
    }

    @Test
    void sparePasskeyIsManagedButLastOneStays() {
      String page = "/account/security";
      RequestPostProcessor full = owner(PASSWORD_AUTHORITY, WEBAUTHN_AUTHORITY);
      jdbcTemplate.update("delete from user_entities where name = ?", OWNER);
      jdbcTemplate.update(
          "insert into user_entities (id, name, display_name) values ('b3du', ?, 'x')", OWNER);
      try {
        addPasskey("a2V5MQ", "Laptop");
        assertThat(mvc.get().uri(page).with(full))
            .bodyText()
            .contains("Laptop", "Dodaj klucz dostępu", "/js/passkeys.js")
            .doesNotContain("passkeys/delete", "Weryfikacja kodem");
        assertThat(delete("a2V5MQ", full)).flash().containsKey("flashError");

        addPasskey("a2V5Mg", "Klucz w sejfie");
        assertThat(mvc.get().uri(page).with(full))
            .bodyText()
            .contains("Klucz w sejfie", "passkeys/delete");
        // Samo hasło, inne konto i wbudowany adres Spring Security nie usuwają kluczy.
        assertThat(delete("a2V5MQ", owner(PASSWORD_AUTHORITY))).hasStatus3xxRedirection();
        delete("a2V5MQ", user(ADMIN).roles("ADMIN"));
        assertThat(mvc.delete().uri("/webauthn/register/a2V5MQ").with(full).with(csrf()))
            .hasStatus(403);
        assertThat(passkeys()).isEqualTo(2);

        assertThat(delete("a2V5MQ", full)).hasRedirectedUrl(page).flash().containsKey("flash");
        assertThat(delete("a2V5Mg", full)).flash().containsKey("flashError");
        assertThat(passkeys()).isEqualTo(1);
      } finally {
        jdbcTemplate.update("delete from user_entities where id = 'b3du'");
      }
    }

    private void addPasskey(String id, String label) {
      jdbcTemplate.update(
          """
          insert into user_credentials (credential_id, user_entity_user_id, public_key,
            signature_count, uv_initialized, backup_eligible, authenticator_transports,
            public_key_credential_type, backup_state, created, last_used, label)
          values (?, 'b3du', '\\x01', 0, true, false, '', 'public-key', false, now(), now(), ?)
          """,
          id,
          label);
    }

    private MvcTestResult delete(String id, RequestPostProcessor who) {
      return mvc.post()
          .uri("/account/security/passkeys/delete")
          .with(who)
          .with(csrf())
          .param("id", id)
          .exchange();
    }

    private int passkeys() {
      return jdbcTemplate.queryForObject("select count(*) from user_credentials", Integer.class);
    }

    @Test
    void otherAdministratorsNeedOnlyPassword() {
      assertThat(
              mvc.get()
                  .uri("/admin")
                  .with(
                      user(ADMIN)
                          .authorities(
                              new SimpleGrantedAuthority("ROLE_ADMIN"),
                              FactorGrantedAuthority.fromAuthority(PASSWORD_AUTHORITY))))
          .hasStatusOk();
    }
  }

  /** Odzyskiwanie hasła i weryfikacja kodem (R-AUTH-11, R-AUTH-12). */
  @Nested
  class AccountSecurity {

    static final String PASSWORD = "haslo-osoby-testowej";
    static final String SECURITY = "/account/security";

    @Test
    void forgottenPasswordIsReplacedByMailedLink() {
      AppUser user = account("reset");
      MockHttpSession session = signIn(user, PASSWORD, "/");
      assertThat(mvc.get().uri(SECURITY).session(session)).hasStatusOk();
      assertThat(mvc.get().uri("/login")).bodyText().contains("href=\"/password/forgot\"");

      // Odpowiedź dla nieznanego adresu jest taka sama.
      for (String email : List.of("nikt@example.test", user.getEmail())) {
        assertThat(post("/password/forgot", null, "email", email))
            .hasRedirectedUrl("/password/forgot?sent=1");
      }
      assertThat(mvc.get().uri("/password/forgot?sent=1")).bodyText().contains("Jeśli podany");
      String link = mailedLink(user);
      String token = link.substring(link.indexOf("token=") + 6);
      assertThat(mvc.get().uri("/password/reset?token=" + token))
          .hasStatusOk()
          .bodyText()
          .contains("Ustaw nowe hasło");
      assertThat(post("/password/reset", null, "token", token, "password", "krotkie"))
          .hasStatusOk()
          .bodyText()
          .contains("co najmniej 12 znaków", token);
      assertThat(post("/password/reset", null, "token", token, "password", "nowe-haslo-osoby"))
          .hasRedirectedUrl("/login");

      // Trwająca sesja przestaje działać, a link nie działa drugi raz.
      assertThat(mvc.get().uri(SECURITY).session(session))
          .hasStatus3xxRedirection()
          .redirectedUrl()
          .contains("/login");
      assertThat(mvc.get().uri("/password/reset?token=" + token))
          .hasRedirectedUrl("/password/forgot");
      assertThat(login(user.getEmail(), PASSWORD)).hasRedirectedUrl("/login?error");
      assertThat(mvc.get().uri(SECURITY).session(signIn(user, "nowe-haslo-osoby", "/")))
          .hasStatusOk();
    }

    @Test
    void passwordRequestsAreLimitedPerAddress() {
      for (int i = 0; i < 5; i++) {
        assertThat(forgotFrom("203.0.113.7")).hasRedirectedUrl("/password/forgot?sent=1");
      }
      assertThat(forgotFrom("203.0.113.7"))
          .hasRedirectedUrl("/password/forgot")
          .flash()
          .containsKey("flashError");
      assertThat(forgotFrom("203.0.113.8")).hasRedirectedUrl("/password/forgot?sent=1");
    }

    private MvcTestResult forgotFrom(String address) {
      return mvc.post()
          .uri("/password/forgot")
          .with(csrf())
          .with(request -> {
            request.setRemoteAddr(address);
            return request;
          })
          .param("email", "nikt@example.test")
          .exchange();
    }

    @Test
    void codeIsRequiredAfterPassword() {
      AppUser user = account("kod");
      user.makeAdministrator();
      users.save(user);
      MockHttpSession session = signIn(user, PASSWORD, "/");
      assertThat(post(SECURITY + "/codes", session, "password", "zle-haslo-osoby"))
          .hasRedirectedUrl(SECURITY);
      assertThat(mvc.get().uri(SECURITY).session(session))
          .bodyText()
          .contains("Nieprawidłowe hasło", "Wyłączona");
      assertThat(mvc.get().uri(SECURITY + "/codes").session(session)).hasRedirectedUrl(SECURITY);
      String secret = startCodes(session);
      assertThat(post(SECURITY + "/codes/confirm", session, "code", "abc"))
          .hasRedirectedUrl(SECURITY + "/codes");
      MvcTestResult enabled =
          post(SECURITY + "/codes/confirm", session, "code", TestTotp.code(secret));
      assertThat(enabled).hasRedirectedUrl(SECURITY);
      @SuppressWarnings("unchecked")
      List<String> recovery =
          (List<String>) enabled.getMvcResult().getFlashMap().get("recoveryCodes");
      assertThat(mvc.get().uri(SECURITY).session(session))
          .bodyText()
          .contains(recovery.get(0), "Pokazujemy je tylko raz", "Włączona");
      assertThat(mvc.get().uri(SECURITY).session(session))
          .bodyText()
          .doesNotContain(recovery.get(0), secret);

      // Samo hasło nie daje żadnych uprawnień.
      MockHttpSession halfway = signIn(user, PASSWORD, "/login/code");
      assertThat(mvc.get().uri("/login/code").session(halfway))
          .hasStatusOk()
          .bodyText()
          .contains("Podaj kod", user.getEmail())
          .doesNotContain("Zalogowano jako");
      assertThat(mvc.get().uri("/login").session(halfway)).hasRedirectedUrl("/login/code");
      assertThat(mvc.get().uri("/incidents/" + DRAFT).session(halfway)).hasStatus(404);
      assertThat(mvc.get().uri("/orgs/acme/members").session(halfway)).hasStatus(403);
      for (String page : List.of(SECURITY, "/admin", "/incidents/new", "/orgs/acme/tasks")) {
        assertThat(mvc.get().uri(page).session(halfway))
            .hasStatus3xxRedirection()
            .redirectedUrl()
            .contains("/login/code");
      }
      for (String action :
          List.of(SECURITY + "/codes/disable", "/webauthn/register", "/account/preferences")) {
        MvcTestResult refused = post(action, halfway, "code", recovery.get(9));
        assertThat(refused.getResponse().getStatus()).as(action).isIn(302, 403);
        assertThat(String.valueOf(refused.getResponse().getRedirectedUrl()))
            .as(action)
            .doesNotEndWith(SECURITY);
      }

      assertThat(post("/login/code", halfway, "code", "zly-kod"))
          .hasStatusOk()
          .bodyText()
          .contains("Kod nie pasuje");
      assertThat(mvc.get().uri("/admin/sync").session(halfway)).hasStatus3xxRedirection();
      // Po kodzie wraca na stronę, od której zaczęło się logowanie.
      assertThat(post("/login/code", halfway, "code", recovery.get(0)))
          .hasStatus3xxRedirection()
          .redirectedUrl()
          .contains("/admin/sync");
      assertThat(mvc.get().uri("/admin").session(halfway)).hasStatusOk();
      assertThat(mvc.get().uri("/login/code").session(halfway)).hasRedirectedUrl("/");

      // Nowe hasło nie omija kodu.
      assertThat(post(SECURITY + "/password", halfway)).hasRedirectedUrl(SECURITY);
      String link = mailedLink(user);
      assertThat(
              post(
                  "/password/reset",
                  null,
                  "token",
                  link.substring(link.indexOf("token=") + 6),
                  "password",
                  "nowe-haslo-osoby"))
          .hasRedirectedUrl("/login");
      MockHttpSession again = signIn(user, "nowe-haslo-osoby", "/login/code");
      assertThat(post("/login/code", again, "code", recovery.get(0)))
          .bodyText()
          .contains("Kod nie pasuje");
      assertThat(post("/login/code", again, "code", recovery.get(1))).hasRedirectedUrl("/");
      assertThat(post(SECURITY + "/codes/disable", again, "code", recovery.get(2)))
          .hasRedirectedUrl(SECURITY);
      signIn(user, "nowe-haslo-osoby", "/");
    }

    @Test
    void codeAttemptsAreLimitedEvenAfterNewLogin() {
      AppUser user = account("limit");
      List<String> recovery = enableCodes(user);
      for (int i = 0; i < 5; i++) {
        // Ponowne zalogowanie hasłem nie zeruje licznika kodów.
        assertThat(post("/login/code", signIn(user, PASSWORD, "/login/code"), "code", "zly" + i))
            .bodyText()
            .contains("Kod nie pasuje");
      }
      assertThat(
              post("/login/code", signIn(user, PASSWORD, "/login/code"), "code", recovery.get(0)))
          .hasStatusOk()
          .bodyText()
          .contains("Za dużo prób");
    }

    @Test
    void administratorHelpsAfterLostPhone() {
      AppUser user = account("telefon");
      enableCodes(user);
      String action = "/admin/users/" + user.getId() + "/codes/disable";
      assertThat(mvc.post().uri(action).with(csrf()).with(user(ANALYST).roles("READER")))
          .hasStatus(403);
      signIn(user, PASSWORD, "/login/code");
      assertThat(mvc.get().uri("/admin").with(user(ADMIN).roles("ADMIN")))
          .bodyText()
          .contains(action);
      MockHttpSession halfway = signIn(user, PASSWORD, "/login/code");
      assertThat(mvc.post().uri(action).with(csrf()).with(user(ADMIN).roles("ADMIN")))
          .hasRedirectedUrl("/admin");
      assertThat(post("/login/code", halfway, "code", "123456")).hasRedirectedUrl("/login");
      signIn(user, PASSWORD, "/");
    }

    @Test
    void newTermsNeedAcceptanceBeforeAnythingElse() {
      AppUser user = account("regulamin");
      user.acceptTerms("dawna", Instant.now());
      users.save(user);
      MockHttpSession session = signIn(user, PASSWORD, "/");
      assertThat(mvc.get().uri("/").session(session)).hasRedirectedUrl("/account/terms");
      assertThat(mvc.get().uri("/account/terms").session(session))
          .bodyText()
          .contains("Zmieniliśmy regulamin", "akceptuję regulamin");
      for (String open : List.of("/privacy", "/account/data", "/account/data/export")) {
        assertThat(mvc.get().uri(open).session(session)).hasStatusOk();
      }
      assertThat(post("/account/terms", session)).hasRedirectedUrl("/");
      assertThat(mvc.get().uri("/").session(session)).hasStatusOk();
      assertThat(mvc.get().uri("/account/terms").session(session)).hasRedirectedUrl("/");
    }

    @Test
    void ownDataCanBeDownloadedCorrectedAndDeleted() {
      AppUser user = account("dane");
      String data = "/account/data";
      assertThat(mvc.get().uri(data)).hasStatus3xxRedirection();
      MockHttpSession session = signIn(user, PASSWORD, "/");
      assertThat(mvc.get().uri(data).session(session)).hasStatusOk();
      MvcTestResult export = mvc.get().uri(data + "/export").session(session).exchange();
      assertThat(export)
          .hasStatusOk()
          .bodyText()
          .contains(user.getEmail())
          .doesNotContain("bcrypt");
      assertThat(export.getResponse().getHeader("Content-Disposition")).contains("attachment");

      post(data + "/name", session, "displayName", "Inna <nazwa>");
      assertThat(mvc.get().uri(data).session(session)).bodyText().contains("Inna &lt;nazwa&gt;");

      assertThat(post(data + "/delete", session, "password", "zle-haslo-osoby"))
          .hasRedirectedUrl(data)
          .flash()
          .containsKey("flashError");
      MockHttpSession other = signIn(user, PASSWORD, "/");
      assertThat(post(data + "/delete", session, "password", PASSWORD))
          .hasRedirectedUrl("/account-deleted");
      assertThat(mvc.get().uri(data).session(other)).hasStatus3xxRedirection();
      assertThat(login(user.getEmail(), PASSWORD)).hasRedirectedUrl("/login?error");
      assertThat(mvc.get().uri("/admin").with(user(ADMIN).roles("ADMIN")))
          .bodyText()
          .doesNotContain(user.getEmail(), "Konto usunięte");

      // Dawna sesja nie działa także wtedy, gdy ktoś założy nowe konto z tym adresem.
      account("dane");
      assertThat(mvc.get().uri(data).session(other)).hasStatus3xxRedirection();
    }

    @Test
    void deletingAccountNeedsCodeWhenEnabled() {
      AppUser user = account("dane-kod");
      List<String> recovery = enableCodes(user);
      MockHttpSession session = signIn(user, PASSWORD, "/login/code");
      post("/login/code", session, "code", recovery.get(0));
      assertThat(post("/account/data/delete", session, "password", PASSWORD))
          .hasRedirectedUrl("/account/data");
      assertThat(
              post("/account/data/delete", session, "password", PASSWORD, "code", recovery.get(1)))
          .hasRedirectedUrl("/account-deleted");
    }

    @Test
    void administratorDeletesAccountOnRequestButOthersCannot() {
      AppUser user = account("wniosek");
      String action = "/admin/users/" + user.getId() + "/delete";
      assertThat(mvc.post().uri(action).with(csrf()).with(user(ANALYST).roles("READER")))
          .hasStatus(403);
      assertThat(users.findByEmail(user.getEmail())).isPresent();
      assertThat(mvc.post().uri(action).with(csrf()).with(user(ADMIN).roles("ADMIN")))
          .flash()
          .containsKey("flash");
      assertThat(users.findByEmail(user.getEmail())).isEmpty();
    }

    private AppUser account(String name) {
      AppUser user =
          new AppUser(name + "@bezpieczenstwo.test", "Osoba " + name, Role.READER, Instant.now());
      user.changePasswordHash(encoder.encode(PASSWORD));
      user.verifyEmail(Instant.now());
      user.acceptTerms(LegalProperties.BUILT_IN_TERMS, Instant.now());
      return users.save(user);
    }

    private MockHttpSession signIn(AppUser user, String password, String next) {
      MvcTestResult result = login(user.getEmail(), password);
      assertThat(result).hasRedirectedUrl(next);
      return (MockHttpSession) result.getRequest().getSession(false);
    }

    private String startCodes(MockHttpSession session) {
      assertThat(post(SECURITY + "/codes", session, "password", PASSWORD))
          .hasRedirectedUrl(SECURITY + "/codes");
      MvcTestResult page = mvc.get().uri(SECURITY + "/codes").session(session).exchange();
      assertThat(page).hasStatusOk().bodyText().contains("src=\"data:image/svg+xml;base64,");
      assertThat(page.getResponse().getHeader("Cache-Control")).contains("no-store");
      return page.getMvcResult().getModelAndView().getModel().get("secret").toString();
    }

    private List<String> enableCodes(AppUser user) {
      MockHttpSession session = signIn(user, PASSWORD, "/");
      String secret = startCodes(session);
      @SuppressWarnings("unchecked")
      List<String> codes =
          (List<String>)
              post(SECURITY + "/codes/confirm", session, "code", TestTotp.code(secret))
                  .getMvcResult()
                  .getFlashMap()
                  .get("recoveryCodes");
      return codes;
    }

    private MvcTestResult post(String uri, MockHttpSession session, String... params) {
      var request = mvc.post().uri(uri).with(csrf());
      if (session != null) {
        request = request.session(session);
      }
      for (int i = 0; i < params.length; i += 2) {
        request = request.param(params[i], params[i + 1]);
      }
      return request.exchange();
    }

    private String mailedLink(AppUser user) {
      ArgumentCaptor<SimpleMailMessage> mail = ArgumentCaptor.forClass(SimpleMailMessage.class);
      verify(mailSender, timeout(5000).atLeastOnce())
          .send(
              argThat((SimpleMailMessage m) ->
                  m != null
                      && m.getTo()[0].equals(user.getEmail())
                      && m.getText().contains("/password/reset?token=")));
      verify(mailSender, atLeastOnce()).send(mail.capture());
      return mail.getAllValues().stream()
          .filter(m -> m.getTo()[0].equals(user.getEmail()))
          .flatMap(m -> m.getText().lines())
          .filter(l -> l.contains("/password/reset?token="))
          .reduce((a, b) -> b)
          .orElseThrow()
          .strip();
    }
  }

  @Nested
  @WithMockUser(username = ADMIN, roles = "ADMIN")
  class Admin {

    @Test
    void foreignIncidentsNeedConnection() {
      assertThat(mvc.get().uri("/incidents/central")).hasStatus(404);
      assertThat(mvc.get().uri("/incidents")).bodyText().doesNotContain("Inne instancje");
    }

    @Test
    void onlyAdministratorStartsSync() {
      assertThat(mvc.post().uri("/admin/sync/run").with(csrf()).with(user(ANALYST).roles()))
          .hasStatus(403);
      assertThat(mvc.post().uri("/admin/sync/run").with(csrf())).hasRedirectedUrl("/admin/sync");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/admin", "/admin/sync", "/admin/reserved-slugs"})
    void adminPagesRender(String url) {
      assertThat(mvc.get().uri(url))
          .hasStatusOk()
          .bodyText()
          .contains("Moderacja", "Zastrzeżone slugi", "Synchronizacja");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/informants", "/orgs/kdr/informants/new", "/orgs/acme/informants/new"})
    void informantPagesRenderForAdmin(String url) {
      assertThat(mvc.get().uri(url)).hasStatusOk().bodyText().contains("Informator");
    }

    @Test
    void adminSeesInformantLinks() {
      assertThat(mvc.get().uri("/")).bodyText().contains("href=\"/informants\"", "Informatorzy");
      assertThat(mvc.get().uri("/orgs/kdr"))
          .bodyText()
          .contains("id=\"infs-h\"", "/orgs/kdr/informants/new");
    }

    @Test
    void moderationListsDraftsUsersAndReservedSlugsFromDatabase() {
      assertThat(mvc.get().uri("/admin"))
          .bodyText()
          .contains(DRAFT, "Anna Analityk", "Właściciel serwisu", "Administrator");
      assertThat(mvc.get().uri("/admin/reserved-slugs"))
          .bodyText()
          .contains("ACME", "KDR", "Właściciel serwisu");
    }

    @Test
    void editsCategories() {
      RequestPostProcessor self = user(ADMIN).roles("ADMIN");
      Map<String, String> fields =
          Map.of("slug", "drony", "name", "Drony <b>", "parent", "physical", "dataLeak", "true");
      assertThat(post("/admin/categories", self, fields)).flash().containsKey("flash");
      assertThat(post("/admin/categories", self, fields)).flash().containsKey("flashError");
      assertThat(mvc.get().uri("/admin/categories"))
          .bodyText()
          .contains(
              "Drony &lt;b&gt;",
              "/admin/categories/drony/delete",
              "<option value=\"physical\" selected>")
          .doesNotContain("Drony <b>", "/admin/categories/access/delete");
      post("/admin/categories/drony", self, Map.of("name", "Bezzałogowce"));
      assertThat(mvc.get().uri("/taxonomy"))
          .bodyText()
          .contains("Bezzałogowce", "Edytuj kategorie")
          .doesNotContain("Drony");
      assertThat(post("/admin/categories/access/delete", self, Map.of()))
          .flash()
          .containsKey("flashError");
      assertThat(post("/admin/categories/drony/delete", self, Map.of()))
          .flash()
          .containsKey("flash");
      assertThat(mvc.get().uri("/taxonomy")).bodyText().doesNotContain("Bezzałogowce");
    }

    @Test
    void reservesAndReleasesSlugs() {
      RequestPostProcessor self = user(ADMIN).roles("ADMIN");
      assertThat(post("/admin/reserved-slugs", self, Map.of("slug", "BANK", "reason", "Znak")))
          .hasRedirectedUrl("/admin/reserved-slugs");
      assertThat(mvc.get().uri("/admin/reserved-slugs"))
          .bodyText()
          .contains("/admin/reserved-slugs/BANK/release", "Znak")
          .doesNotContain("/admin/reserved-slugs/ACME/release");
      assertThat(post("/admin/reserved-slugs/BANK/release", self, Map.of()))
          .flash()
          .containsKey("flash");
      assertThat(post("/admin/reserved-slugs/KDR/release", self, Map.of()))
          .flash()
          .containsKey("flashError");
    }

    @Test
    void verifiesOrganizationAndSeesWholeCatalog() {
      RequestPostProcessor self = user(ADMIN).roles("ADMIN");
      assertThat(mvc.get().uri("/orgs/or1")).bodyText().contains("Oznacz jako zweryfikowaną");
      post("/orgs/or1/verified", self, Map.of("verified", "true"));
      assertThat(organizationService.get("or1").isVerified()).isTrue();
      post("/orgs/or1/verified", self, Map.of("verified", "false"));
      assertThat(organizationService.get("or1").isVerified()).isFalse();
      assertThat(mvc.get().uri("/cve/CVE-2024-3094")).hasStatusOk();
    }

    @Test
    void administratorManagesEveryOrganization() {
      assertThat(mvc.get().uri("/orgs/or1/members")).hasStatusOk().bodyText().contains("Dodaj");
      assertThat(mvc.get().uri("/incidents/" + PHISHING + "/edit")).hasStatusOk();
    }
  }

  private String body(String url) {
    try {
      return mvc.get()
          .uri(url)
          .exchange()
          .getResponse()
          .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    } catch (java.io.UnsupportedEncodingException e) {
      throw new IllegalStateException(e);
    }
  }

  /** Identyfikator podpięcia z okna „Stan naprawy” na zakładce CVE/CWE. */
  private static long linkId(String page, String reference) {
    var matcher =
        java.util.regex.Pattern.compile(
                "id=\"edit-vuln-(\\d+)-h\">Stan naprawy <span class=\"mono\">"
                    + java.util.regex.Pattern.quote(reference)
                    + "<")
            .matcher(page);
    assertThat(matcher.find()).as("okno edycji %s", reference).isTrue();
    return Long.parseLong(matcher.group(1));
  }

  private static org.springframework.util.MultiValueMap<String, String> form(
      Map<String, String> values) {
    var params = new org.springframework.util.LinkedMultiValueMap<String, String>();
    values.forEach(params::add);
    return params;
  }

  @TestConfiguration(proxyBeanMethods = false)
  static class Postgres {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
      return new PostgreSQLContainer("postgres:17-alpine")
          // Baza jednorazowa: tmpfs i bez fsync (szybki start na Docker Desktop).
          .withEnv("POSTGRES_INITDB_ARGS", "--no-sync")
          .withTmpFs(Map.of("/var/lib/postgresql/data", "rw"))
          .withCommand("postgres", "-c", "fsync=off", "-c", "full_page_writes=off")
          .withStartupTimeout(Duration.ofMinutes(3));
    }
  }
}
