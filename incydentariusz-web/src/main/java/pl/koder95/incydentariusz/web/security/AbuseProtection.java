package pl.koder95.incydentariusz.web.security;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Duration;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * Limity prób: logowanie (5 nieudanych w 15 minut na adres e-mail i 20 na adres IP) oraz
 * rejestracja (5 na godzinę z jednego adresu IP).
 */
@Component
public class AbuseProtection {

  static final int FAILURES_PER_ACCOUNT = 5;
  static final int FAILURES_PER_ADDRESS = 20;
  static final int REGISTRATIONS_PER_ADDRESS = 5;

  private final RequestThrottle accountFailures;
  private final RequestThrottle addressFailures;
  private final RequestThrottle registrations;

  AbuseProtection(Clock clock) {
    Duration quarter = Duration.ofMinutes(15);
    this.accountFailures = new RequestThrottle(FAILURES_PER_ACCOUNT, quarter, clock);
    this.addressFailures = new RequestThrottle(FAILURES_PER_ADDRESS, quarter, clock);
    this.registrations = new RequestThrottle(REGISTRATIONS_PER_ADDRESS, Duration.ofHours(1), clock);
  }

  /** Czy logowanie na to konto lub z tego adresu jest chwilowo wstrzymane. */
  boolean isLoginBlocked(HttpServletRequest request) {
    String account = account(request);
    return addressFailures.isBlocked(request.getRemoteAddr())
        || account != null && accountFailures.isBlocked(account);
  }

  /** Zapisuje nieudane logowanie (złe hasło albo nieznany adres). */
  void loginFailed(HttpServletRequest request) {
    addressFailures.record(request.getRemoteAddr());
    String account = account(request);
    if (account != null) {
      accountFailures.record(account);
    }
  }

  /** Udane logowanie zeruje licznik konta. */
  void loginSucceeded(HttpServletRequest request) {
    String account = account(request);
    if (account != null) {
      accountFailures.reset(account);
    }
  }

  /** Czy z tego adresu wyczerpano limit rejestracji; wywołanie liczy się jako próba. */
  public boolean tryRegister(HttpServletRequest request) {
    String address = request.getRemoteAddr();
    if (registrations.isBlocked(address)) {
      return false;
    }
    registrations.record(address);
    return true;
  }

  private static String account(HttpServletRequest request) {
    String username = request.getParameter("username");
    return username == null ? null : username.strip().toLowerCase(Locale.ROOT);
  }
}
