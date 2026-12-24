package pl.koder95.incydentariusz.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import pl.koder95.incydentariusz.user.AccountService;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.web.security.CurrentAccount;

/**
 * Prosi zalogowaną osobę o akceptację nowej wersji regulaminu, zanim pokaże jej inne strony
 * (R-LAW-3). Bez akceptacji dostępne są strony prawne i „Twoje dane”, żeby można było pobrać dane
 * albo usunąć konto.
 */
@Configuration(proxyBeanMethods = false)
class TermsGate implements WebMvcConfigurer {

  static final String PATH = "/account/terms";

  private final CurrentAccount account;
  private final AccountService accounts;

  TermsGate(CurrentAccount account, AccountService accounts) {
    this.account = account;
    this.accounts = accounts;
  }

  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    registry
        .addInterceptor(new Gate())
        .excludePathPatterns(
            PATH,
            AccountTabs.DATA + "/**",
            "/privacy",
            "/terms",
            "/contact",
            "/accessibility",
            "/report",
            "/unsubscribe",
            "/login/**",
            "/password/**",
            "/error",
            "/css/**",
            "/js/**",
            "/img/**",
            "/api/**",
            "/feeds/**");
  }

  private final class Gate implements HandlerInterceptor {

    @Override
    public boolean preHandle(
        HttpServletRequest request, HttpServletResponse response, Object handler)
        throws IOException {
      if (!"GET".equals(request.getMethod())) {
        return true;
      }
      AppUser user = account.get();
      if (user == null || !accounts.awaitsTerms(user)) {
        return true;
      }
      response.sendRedirect(request.getContextPath() + PATH);
      return false;
    }
  }
}
