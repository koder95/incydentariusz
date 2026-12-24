package pl.koder95.incydentariusz.user;

import java.util.Objects;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;

/** Zarządzanie kontami przez administrację instancji. */
@Service
@Transactional
public class AccountService {

  private final AppUserRepository users;
  private final PasswordEncoder passwordEncoder;

  AccountService(AppUserRepository users, PasswordEncoder passwordEncoder) {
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
}
