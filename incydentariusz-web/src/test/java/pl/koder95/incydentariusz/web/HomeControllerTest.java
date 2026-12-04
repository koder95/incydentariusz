package pl.koder95.incydentariusz.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import pl.koder95.incydentariusz.web.security.WebSecurityConfiguration;

@WebMvcTest(HomeController.class)
@Import(WebSecurityConfiguration.class)
class HomeControllerTest {

  @Autowired MockMvcTester mvc;

  @Test
  void homePageIsPublicAndRendersLayout() {
    assertThat(mvc.get().uri("/"))
        .hasStatusOk()
        .hasViewName("index")
        .bodyText()
        .contains("<title>Incydentariusz</title>", "/css/app.css");
  }

  @Test
  void responsesCarrySecurityHeaders() {
    assertThat(mvc.get().uri("/"))
        .headers()
        .containsHeader("Content-Security-Policy")
        .containsHeader("X-Content-Type-Options");
  }

  @Test
  void nonPublicPagesRequireLogin() {
    assertThat(mvc.get().uri("/account")).hasStatus3xxRedirection();
  }
}
