package pl.koder95.incydentariusz.web.security;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.web.webauthn.api.CredentialRecord;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialUserEntity;
import org.springframework.security.web.webauthn.management.PublicKeyCredentialUserEntityRepository;
import org.springframework.security.web.webauthn.management.UserCredentialRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;

/** Zarejestrowane klucze dostępu konta. */
@Component
public class Passkeys {

  private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd.MM.yyyy");

  private final PublicKeyCredentialUserEntityRepository userEntities;
  private final UserCredentialRepository credentials;
  private final JdbcClient jdbc;
  private final IncydentariuszProperties properties;

  Passkeys(
      PublicKeyCredentialUserEntityRepository userEntities,
      UserCredentialRepository credentials,
      JdbcClient jdbc,
      IncydentariuszProperties properties) {
    this.userEntities = userEntities;
    this.credentials = credentials;
    this.jdbc = jdbc;
    this.properties = properties;
  }

  /** Liczba kluczy zarejestrowanych dla konta o podanym adresie e-mail. */
  public int count(String email) {
    PublicKeyCredentialUserEntity entity = userEntities.findByUsername(email);
    return entity == null ? 0 : credentials.findByUserId(entity.getId()).size();
  }

  /**
   * Klucz na liście.
   *
   * @param created dzień dodania
   * @param lastUsed dzień ostatniego użycia
   */
  public record Entry(String id, String label, String created, String lastUsed) {}

  /** Klucze konta od najstarszego. */
  public List<Entry> of(String email) {
    PublicKeyCredentialUserEntity entity = userEntities.findByUsername(email);
    return entity == null
        ? List.of()
        : credentials.findByUserId(entity.getId()).stream()
            .sorted(Comparator.comparing(CredentialRecord::getCreated))
            .map(c ->
                new Entry(
                    c.getCredentialId().toBase64UrlString(),
                    c.getLabel(),
                    day(c.getCreated()),
                    day(c.getLastUsed())))
            .toList();
  }

  /**
   * Usuwa klucz konta.
   *
   * @throws RuleViolationException gdy to ostatni klucz; samo hasło wystarczyłoby wtedy do dodania
   *     nowego
   * @throws ResourceNotFoundException gdy konto nie ma takiego klucza
   */
  @Transactional
  public void remove(String email, String id) {
    // Blokada, żeby dwa równoczesne żądania nie usunęły razem wszystkich kluczy.
    List<String> own =
        jdbc.sql(
                """
                select c.credential_id from user_credentials c
                join user_entities e on e.id = c.user_entity_user_id
                where e.name = :email for update of c
                """)
            .param("email", email)
            .query(String.class)
            .list();
    if (!own.contains(id)) {
      throw new ResourceNotFoundException("Nie ma takiego klucza dostępu.");
    }
    if (own.size() == 1) {
      throw new RuleViolationException("Nie można usunąć ostatniego klucza. Najpierw dodaj nowy.");
    }
    jdbc.sql("delete from user_credentials where credential_id = :id").param("id", id).update();
  }

  private String day(Instant instant) {
    return DAY.format(instant.atZone(properties.timeZone()));
  }
}
