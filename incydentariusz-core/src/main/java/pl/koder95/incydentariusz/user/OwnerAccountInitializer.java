package pl.koder95.incydentariusz.user;

import java.time.Clock;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;

/**
 * Przy starcie zakłada konto właściciela serwisu z {@code incydentariusz.owner-email}, jeśli
 * jeszcze go nie ma. Do tego konta należą organizacje ACME i KDR oraz ich zastrzeżone slugi.
 */
@Component
@Order(0)
class OwnerAccountInitializer implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(OwnerAccountInitializer.class);

  private final AppUserRepository users;
  private final IncydentariuszProperties properties;
  private final Clock clock;

  OwnerAccountInitializer(
      AppUserRepository users, IncydentariuszProperties properties, Clock clock) {
    this.users = users;
    this.properties = properties;
    this.clock = clock;
  }

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    String email = properties.ownerEmail();
    if (email == null || email.isBlank()) {
      log.info("Brak incydentariusz.owner-email: konto właściciela serwisu nie zostanie założone.");
      return;
    }
    String normalized = email.strip().toLowerCase(Locale.ROOT);
    if (users.findByServiceOwnerTrue().isPresent()) {
      return;
    }
    AppUser owner =
        users
            .findByEmail(normalized)
            .orElseGet(
                () -> new AppUser(normalized, "Właściciel serwisu", Role.ADMIN, clock.instant()));
    owner.makeServiceOwner();
    users.save(owner);
    log.info("Założono konto właściciela serwisu: {}", normalized);
  }
}
