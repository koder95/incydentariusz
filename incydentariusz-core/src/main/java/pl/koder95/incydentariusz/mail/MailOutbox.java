package pl.koder95.incydentariusz.mail;

import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Wstawia wiadomości do kolejki w bieżącej transakcji. Dzięki temu wiadomość powstaje tylko wtedy,
 * gdy zapisał się jej powód (np. powiadomienie), a wysyła ją {@link OutboxSender}.
 */
@Service
public class MailOutbox {

  private final OutboxEmailRepository outbox;
  private final Clock clock;

  MailOutbox(OutboxEmailRepository outbox, Clock clock) {
    this.outbox = outbox;
    this.clock = clock;
  }

  /**
   * Dodaje wiadomość do kolejki.
   *
   * @param recipient adres odbiorcy
   * @param subject temat
   * @param body treść (zwykły tekst)
   * @param unsubscribeUrl link wypisu do nagłówka {@code List-Unsubscribe}; opcjonalny
   * @return zapisana wiadomość
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public OutboxEmail enqueue(String recipient, String subject, String body, String unsubscribeUrl) {
    return outbox.save(new OutboxEmail(recipient, subject, body, unsubscribeUrl, clock.instant()));
  }
}
