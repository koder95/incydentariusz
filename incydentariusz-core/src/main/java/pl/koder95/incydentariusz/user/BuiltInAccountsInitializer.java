package pl.koder95.incydentariusz.user;

import java.time.Clock;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;

/**
 * Przy starcie zakłada brakujące konta wbudowane:
 *
 * <ul>
 *   <li>właściciela serwisu ({@link AppUser#SERVICE_OWNER_EMAIL}, adres niekonfigurowalny), do
 *       którego należą ACME, KDR i zastrzeżone slugi,
 *   <li>głównego informatora z {@code incydentariusz.main-informant-email}, czyli administratora
 *       tej instancji, bez praw do slugów właściciela serwisu.
 * </ul>
 *
 * <p>Hasło z {@code incydentariusz.admin-password} dostaje tylko jedno z nich: główny informator, a
 * gdy go nie wskazano (centrala), właściciel serwisu. Adresy kont wbudowanych są od razu
 * potwierdzone.
 */
@Component
@Order(0)
class BuiltInAccountsInitializer implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(BuiltInAccountsInitializer.class);

  private final AppUserRepository users;
  private final IncydentariuszProperties properties;
  private final PasswordEncoder passwordEncoder;
  private final Clock clock;

  BuiltInAccountsInitializer(
      AppUserRepository users,
      IncydentariuszProperties properties,
      PasswordEncoder passwordEncoder,
      Clock clock) {
    this.users = users;
    this.properties = properties;
    this.passwordEncoder = passwordEncoder;
    this.clock = clock;
  }

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    AppUser owner = ensureServiceOwner();
    String informantEmail = properties.mainInformantEmail();
    boolean central = informantEmail == null || informantEmail.isBlank();
    AppUser administrator = central ? owner : ensureMainInformant(informantEmail);
    applyPassword(administrator, properties.adminPassword());
  }

  private AppUser ensureServiceOwner() {
    AppUser owner =
        users
            .findByServiceOwnerTrue()
            .orElseGet(() -> {
              AppUser created = findOrCreate(AppUser.SERVICE_OWNER_EMAIL, "Właściciel serwisu");
              created.makeServiceOwner();
              log.info("Założono konto właściciela serwisu.");
              return created;
            });
    // Adres jest stały i należy do właściciela; konta sprzed potwierdzania adresów też go dostają.
    if (!owner.isEmailVerified()) {
      owner.verifyEmail(clock.instant());
    }
    return users.save(owner);
  }

  private AppUser ensureMainInformant(String email) {
    AppUser informant = findOrCreate(email.strip().toLowerCase(Locale.ROOT), "Główny informator");
    informant.makeAdministrator();
    informant.verifyEmail(clock.instant());
    return users.save(informant);
  }

  private void applyPassword(AppUser administrator, String password) {
    if (password == null || password.isBlank()) {
      if (administrator.getPasswordHash() == null) {
        log.warn(
            "Administrator nie ma hasła i nie może się zalogować. Ustaw"
                + " INCYDENTARIUSZ_ADMIN_PASSWORD.");
      }
      return;
    }
    if (!PasswordRules.isAcceptable(password)) {
      throw new IllegalStateException(
          "INCYDENTARIUSZ_ADMIN_PASSWORD: " + PasswordRules.DESCRIPTION);
    }
    String current = administrator.getPasswordHash();
    if (current == null || !passwordEncoder.matches(password, current)) {
      administrator.changePasswordHash(passwordEncoder.encode(password));
      log.info("Ustawiono hasło administratora z konfiguracji.");
    }
  }

  private AppUser findOrCreate(String email, String displayName) {
    return users
        .findByEmail(email)
        .orElseGet(() -> new AppUser(email, displayName, Role.ADMIN, clock.instant()));
  }
}
