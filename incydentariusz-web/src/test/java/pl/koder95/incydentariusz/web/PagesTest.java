package pl.koder95.incydentariusz.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import pl.koder95.incydentariusz.web.mock.MockData;
import pl.koder95.incydentariusz.web.security.WebSecurityConfiguration;

/**
 * Renderuje każdą stronę makiet. Kompilator Mustache zgłasza brakujące klucze, więc test wyłapuje
 * literówki w szablonach i niespójności modeli widoków.
 */
@WebMvcTest
@Import({WebSecurityConfiguration.class, MustacheConfiguration.class, MockData.class})
class PagesTest {

  @Autowired MockMvcTester mvc;

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/",
        "/incidents",
        "/incidents?severity=HIGH&status=RESOLVED",
        "/incidents?org=acme&q=sesji",
        "/incidents?q=nic-takiego",
        "/incidents/INC-ACME-WEB-2026-0042",
        "/incidents/INC-ACME-WEB-2026-0042/vulnerabilities",
        "/incidents/INC-ACME-WEB-2026-0042/remediation",
        "/incidents/INC-OR1-OPS-2026-0003",
        "/incidents/INC-OR1-OPS-2026-0003/vulnerabilities",
        "/incidents/INC-KDR-SEC-2026-0007/remediation",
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
        "/informants",
        "/informants/INF-0193",
        "/informants/INF-0011",
        "/taxonomy",
        "/login",
        "/login?error",
        "/register"
      })
  void publicPagesRenderForAnonymous(String url) {
    assertThat(mvc.get().uri(url))
        .hasStatusOk()
        .bodyText()
        .contains("</html>", "/css/app.css", "Załóż konto")
        .doesNotContain("{{");
  }

  @Test
  void unknownIncidentIs404() {
    assertThat(mvc.get().uri("/incidents/INC-XXX-YYY-2026-0001")).hasStatus(404);
  }

  @Test
  void typedIncidentIdRedirectsToIncident() {
    assertThat(mvc.get().uri("/incidents?q=inc-acme-web-2026-0042"))
        .hasStatus3xxRedirection()
        .hasRedirectedUrl("/incidents/INC-ACME-WEB-2026-0042");
  }

  @ParameterizedTest
  @ValueSource(strings = {"/account/notifications", "/incidents/new", "/admin"})
  void protectedPagesRedirectAnonymousToLogin(String url) {
    assertThat(mvc.get().uri(url)).hasStatus3xxRedirection().redirectedUrl().endsWith("/login");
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
          "/incidents/INC-ACME-WEB-2026-0042/edit",
          "/account/notifications",
          "/account/subscriptions",
          "/orgs/kdr/informants/new",
          "/orgs/fbr/informants/new",
          "/orgs/or1/informants/new"
        })
    void accountPagesRender(String url) {
      assertThat(mvc.get().uri(url))
          .hasStatusOk()
          .bodyText()
          .contains("Wyloguj", "Subskrypcje")
          .doesNotContain("Załóż konto</a>");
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
  }
}
