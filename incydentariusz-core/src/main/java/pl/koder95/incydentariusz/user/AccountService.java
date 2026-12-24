package pl.koder95.incydentariusz.user;

import java.time.Clock;
import java.util.Objects;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.LegalProperties;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;

/** Zarządzanie kontami przez administrację instancji. */
@Service
@Transactional
public class AccountService {

  private final AppUserRepository users;
  private final PasswordEncoder passwordEncoder;
  private final LegalProperties legal;
  private final Clock clock;

  AccountService(
      AppUserRepository users,
      PasswordEncoder passwordEncoder,
      LegalProperties legal,
      Clock clock) {
    this.legal = legal;
    this.clock = clock;
    this.users = users;
    this.passwordEncoder = passwordEncoder;
  }

  /**
   * Wyłącza albo włącza konto. Wyłączone konto traci wszystkie uprawnienia (R-ROLE-5).
   *
   * @param userId konto do zmiany
   * @param enabled czy konto ma być włączone
   * @param actor administrator wykonujący zmianę
   * @return zmienione konto
   * @throws RuleViolationException przy próbie wyłączenia własnego konta albo konta właściciela
   *     serwisu
   */
  public AppUser setEnabled(long userId, boolean enabled, AppUser actor) {
    AppUser user =
        users
            .findById(userId)
            .filter(u -> !u.isDeleted())
            .orElseThrow(() -> new ResourceNotFoundException("Nie ma takiego konta."));
    if (!enabled && user.isServiceOwner()) {
      throw new RuleViolationException("Konta właściciela serwisu nie można wyłączyć.");
    }
    if (!enabled && actor != null && Objects.equals(user.getId(), actor.getId())) {
      throw new RuleViolationException("Nie można wyłączyć własnego konta.");
    }
    user.changeEnabled(enabled);
    return user;
  }

  /** Czy to hasło konta: potwierdza, że zmianę robi jego osoba, a nie ktoś przy otwartej sesji. */
  @Transactional(readOnly = true)
  public boolean isPassword(AppUser user, String password) {
    return password != null
        && user.getPasswordHash() != null
        && passwordEncoder.matches(password, user.getPasswordHash());
  }

  /**
   * Zmienia nazwę wyświetlaną.
   *
   * @throws RuleViolationException gdy nazwa ma niewłaściwą długość
   */
  public void rename(AppUser user, String displayName) {
    users.findById(user.getId()).orElseThrow().rename(RegistrationService.checkName(displayName));
  }

  /** Zapisuje akceptację bieżącej wersji regulaminu. */
  public void acceptTerms(AppUser user) {
    users.findById(user.getId()).orElseThrow().acceptTerms(legal.termsVersion(), clock.instant());
  }

  /**
   * Czy konto musi jeszcze zaakceptować bieżący regulamin. Administracja prowadzi serwis, więc
   * niczego sama ze sobą nie zawiera.
   */
  @Transactional(readOnly = true)
  public boolean awaitsTerms(AppUser user) {
    return user.getRole() != Role.ADMIN && !legal.termsVersion().equals(user.getTermsVersion());
  }
}
