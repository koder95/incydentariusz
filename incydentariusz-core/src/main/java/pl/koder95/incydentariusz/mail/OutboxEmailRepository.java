package pl.koder95.incydentariusz.mail;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Kolejka wiadomości e-mail. */
public interface OutboxEmailRepository extends JpaRepository<OutboxEmail, Long> {

  /**
   * Wiadomości gotowe do wysłania, zablokowane do końca transakcji. Równoległe instancje pomijają
   * wiersze zablokowane przez inne, więc żadna wiadomość nie wychodzi dwa razy. Wymaga trwającej
   * transakcji: bez niej blokada znika od razu, a zmiany statusu nie zostają zapisane, więc
   * wiadomość wychodziłaby przy każdym przebiegu.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  @Query(
      value =
          "select * from outbox_email where status = 'PENDING' and next_attempt_at <= :now"
              + " order by id limit :limit for update skip locked",
      nativeQuery = true)
  List<OutboxEmail> lockDue(@Param("now") Instant now, @Param("limit") int limit);

  List<OutboxEmail> findByRecipientOrderByIdAsc(String recipient);
}
