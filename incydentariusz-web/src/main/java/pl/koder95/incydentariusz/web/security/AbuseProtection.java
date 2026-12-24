package pl.koder95.incydentariusz.web.security;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Duration;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * Limity prób: logowanie (5 nieudanych w 15 minut na adres e-mail i 20 na adres IP), kody drugiego
 * składnika (5 w 15 minut na konto), rejestracja i prośby o hasło (po 5 na godzinę z jednego adresu
 * IP) oraz zgłoszenia treści (10 na godzinę z adresu IP).
 */
@Component
public class AbuseProtection {

  static final int FAILURES_PER_ACCOUNT = 5;
  static final int FAILURES_PER_ADDRESS = 20;
  static final int REGISTRATIONS_PER_ADDRESS = 5;
  static final int RESETS_PER_ADDRESS = 5;
  static final int CODES_PER_ACCOUNT = 5;
  static final int REPORTS_PER_ADDRESS = 10;

  /** Komunikat po wyczerpaniu prób kodu. */
  public static final String CODES_BLOCKED = "Za dużo prób. Spróbuj ponownie za 15 minut.";

  private final RequestThrottle accountFailures;
  private final RequestThrottle addressFailures;
  private final RequestThrottle registrations;
  private final RequestThrottle resets;
  private final RequestThrottle codes;
  private final RequestThrottle reports;

  AbuseProtection(Clock clock) {
    Duration quarter = Duration.ofMinutes(15);
    this.accountFailures = new RequestThrottle(FAILURES_PER_ACCOUNT, quarter, clock);
    this.addressFailures = new RequestThrottle(FAILURES_PER_ADDRESS, quarter, clock);
    this.registrations = new RequestThrottle(REGISTRATIONS_PER_ADDRESS, Duration.ofHours(1), clock);
    this.resets = new RequestThrottle(RESETS_PER_ADDRESS, Duration.ofHours(1), clock);
    this.reports = new RequestThrottle(REPORTS_PER_ADDRESS, Duration.ofHours(1), clock);
    this.codes = new RequestThrottle(CODES_PER_ACCOUNT, quarter, clock);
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

  /** Czy z tego adresu można jeszcze prosić o hasło; wywołanie liczy się jako próba. */
  public boolean tryPasswordReset(HttpServletRequest request) {
    return resets.tryRecord(request.getRemoteAddr());
  }

  /** Czy z tego adresu można jeszcze zgłaszać treści; wywołanie liczy się jako próba. */
  public boolean tryReport(HttpServletRequest request) {
    return reports.tryRecord(request.getRemoteAddr());
  }

  /** Nowe hasło zdejmuje blokadę logowania po nieudanych próbach. */
  public void passwordChanged(String email) {
    accountFailures.reset(email);
  }

  /**
   * Czy konto może jeszcze podać kod; wywołanie liczy się jako próba. Licznik jest osobny od haseł,
   * bo ten, kto zna hasło, zerowałby go logowaniem.
   */
  public boolean tryCode(String email) {
    return codes.tryRecord(email);
  }

  /** Poprawny kod zeruje licznik. */
  public void codeAccepted(String email) {
    codes.reset(email);
  }

  private static String account(HttpServletRequest request) {
    String username = request.getParameter("username");
    return username == null ? null : username.strip().toLowerCase(Locale.ROOT);
  }
}
