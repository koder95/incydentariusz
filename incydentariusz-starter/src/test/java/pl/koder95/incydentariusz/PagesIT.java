package pl.koder95.incydentariusz;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

import java.time.Duration;
import java.time.Year;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Renderuje strony na prawdziwej bazie z danymi demonstracyjnymi i sprawdza formularze. Kompilator
 * Mustache zgłasza brakujące klucze, więc test wyłapuje też literówki w szablonach.
 */
@SpringBootTest(
    properties = {
      "incydentariusz.demo-data=true",
      "incydentariusz.main-informant-email=informator@example.test",
      "incydentariusz.admin-password=haslo-testowe-1"
    })
@AutoConfigureMockMvc
@Import(PagesIT.Postgres.class)
@Testcontainers(disabledWithoutDocker = true)
class PagesIT {

  static final String YEAR = String.valueOf(Year.now().getValue());
  static final String LOG4SHELL = "INC-ACME-WEB-" + YEAR + "-0042";
  static final String PHISHING = "INC-OR1-OPS-" + YEAR + "-0003";
  static final String DRAFT = "INC-ACME-WEB-" + YEAR + "-0043";

  @Autowired MockMvcTester mvc;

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
        "/informants",
        "/informants/INF-0193",
        "/taxonomy",
        "/login",
        "/login?error",
        "/register");
  }

  @ParameterizedTest
  @MethodSource("publicPages")
  void publicPagesRenderForAnonymous(String url) {
    assertThat(mvc.get().uri(url))
        .hasStatusOk()
        .bodyText()
        .contains("</html>", "/css/app.css", "Załóż konto")
        .doesNotContain("{{");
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
  @ValueSource(strings = {"/incidents/INC-XXX-YYY-2026-0001", "/incidents/nie-id", "/orgs/brak"})
  void unknownResourcesAre404(String url) {
    assertThat(mvc.get().uri(url)).hasStatus(404);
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
  @ValueSource(strings = {"/account/notifications", "/incidents/new", "/admin"})
  void protectedPagesRedirectAnonymousToLogin(String url) {
    assertThat(mvc.get().uri(url)).hasStatus3xxRedirection().redirectedUrl().endsWith("/login");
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

  @Nested
  @WithMockUser(username = "analityk")
  class SignedInUser {

    @ParameterizedTest
    @ValueSource(
        strings = {
          "/",
          "/incidents/new",
          "/account/notifications",
          "/account/subscriptions",
          "/orgs/kdr/informants/new",
          "/orgs/fbr/informants/new"
        })
    void accountPagesRender(String url) {
      assertThat(mvc.get().uri(url))
          .hasStatusOk()
          .bodyText()
          .contains("Wyloguj", "Subskrypcje")
          .doesNotContain("Załóż konto</a>", "{{");
    }

    @Test
    void editFormIsPrefilled() {
      assertThat(mvc.get().uri("/incidents/" + LOG4SHELL + "/edit"))
          .hasStatusOk()
          .bodyText()
          .contains(
              "value=\"Zdalne wykonanie kodu w sklepie",
              "value=\"2026-11-28T09:14\"",
              "value=\"rce\" checked",
              "<option value=\"shop\" selected>");
    }

    @Test
    void draftIsVisibleWithPublishAction() {
      assertThat(mvc.get().uri("/incidents/" + DRAFT))
          .hasStatusOk()
          .bodyText()
          .contains("Szkic", "Usuń szkic", "<option value=\"PUBLISHED\">Opublikowany</option>");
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
                          "target", "acme/infra",
                          "title", "Nieudana próba logowania <b>siłowego</b>",
                          "summary", "Seria prób logowania na konto serwisowe.",
                          "description", "### Przebieg\n\n<script>alert(1)</script>",
                          "severity", "LOW",
                          "cvssScore", "3.1",
                          "detectedAt", YEAR + "-12-07T08:15",
                          "categories", "recon")))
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
              "Szkic")
          .doesNotContain("<script>alert(1)</script>");

      assertThat(
              mvc.post()
                  .uri(location)
                  .with(csrf())
                  .params(
                      form(
                          Map.of(
                              "title", "Atak siłowy na konto serwisowe",
                              "severity", "MEDIUM",
                              "detectedAt", YEAR + "-12-07T08:15"))))
          .hasStatus3xxRedirection()
          .hasRedirectedUrl(location);

      assertThat(mvc.post().uri(location + "/status").with(csrf()).param("status", "PUBLISHED"))
          .hasStatus3xxRedirection();
      assertThat(mvc.post().uri(location + "/status").with(csrf()).param("status", "RESOLVED"))
          .hasStatus3xxRedirection();

      assertThat(mvc.get().uri(location).with(user("anonim").roles()))
          .bodyText()
          .contains("Atak siłowy na konto serwisowe", "Rozwiązany");
    }

    @Test
    void invalidTransitionShowsErrorMessage() {
      MvcTestResult result =
          mvc.post()
              .uri("/incidents/" + PHISHING + "/status")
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
                              "detectedAt", "jutro"))))
          .hasStatusOk()
          .bodyText()
          .contains("Popraw pola: wykrycie.", "Zgłoś incydent");

      assertThat(
              mvc.post()
                  .uri("/incidents")
                  .with(csrf())
                  .params(
                      form(
                          Map.of(
                              "target", "acme/old",
                              "title", "Do archiwum",
                              "severity", "LOW",
                              "detectedAt", YEAR + "-01-01T00:00"))))
          .hasStatusOk()
          .bodyText()
          .contains("zarchiwizowana");
    }

    @Test
    void groupCanBeCreatedButNotWithReservedFormat() {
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
    void adminIsForbiddenForNonAdmin() {
      assertThat(mvc.get().uri("/admin")).hasStatus(403);
    }
  }

  @Nested
  @WithMockUser(username = "admin", roles = "ADMIN")
  class Admin {

    @ParameterizedTest
    @ValueSource(strings = {"/admin", "/admin/sync", "/admin/reserved-slugs"})
    void adminPagesRender(String url) {
      assertThat(mvc.get().uri(url))
          .hasStatusOk()
          .bodyText()
          .contains("Moderacja", "Zastrzeżone slugi", "Synchronizacja");
    }

    @Test
    void moderationListsDraftsAndReservedSlugsComeFromDatabase() {
      assertThat(mvc.get().uri("/admin")).bodyText().contains(DRAFT);
      assertThat(mvc.get().uri("/admin/reserved-slugs"))
          .bodyText()
          .contains("ACME", "KDR", "Właściciel serwisu");
    }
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
