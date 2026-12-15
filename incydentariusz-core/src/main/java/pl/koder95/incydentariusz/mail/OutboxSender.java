package pl.koder95.incydentariusz.mail;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;

/**
 * Wysyła wiadomości z kolejki. Nieudane próby ponawia z rosnącą przerwą, a po {@value
 * OutboxEmail#MAX_ATTEMPTS} próbach oznacza wiadomość jako niewysłaną.
 */
@Component
public class OutboxSender {

  static final int BATCH = 20;

  private static final Logger log = LoggerFactory.getLogger(OutboxSender.class);

  private final OutboxEmailRepository outbox;
  private final ObjectProvider<JavaMailSender> mailSender;
  private final IncydentariuszProperties properties;
  private final Clock clock;

  OutboxSender(
      OutboxEmailRepository outbox,
      ObjectProvider<JavaMailSender> mailSender,
      IncydentariuszProperties properties,
      Clock clock) {
    this.outbox = outbox;
    this.mailSender = mailSender;
    this.properties = properties;
    this.clock = clock;
  }

  /**
   * Wysyła wiadomości, na które przyszła pora. Uruchamiane cyklicznie przez proxy komponentu, więc
   * blokady wierszy i zmiany statusu dzieją się w jednej transakcji (nie wywołuj z tej klasy).
   *
   * @return liczba wysłanych wiadomości
   */
  @Scheduled(
      fixedDelayString = "${incydentariusz.mail.outbox-interval:PT30S}",
      initialDelayString = "${incydentariusz.mail.outbox-interval:PT30S}")
  @Transactional
  public int sendDue() {
    JavaMailSender sender = mailSender.getIfAvailable();
    if (sender == null) {
      return 0;
    }
    Instant now = clock.instant();
    List<OutboxEmail> due = outbox.lockDue(now, BATCH);
    int sent = 0;
    for (OutboxEmail email : due) {
      try {
        sender.send(message(sender, email));
        email.sent(now);
        sent++;
      } catch (MailException | MessagingException e) {
        email.failed(e.getMessage(), now);
        log.warn(
            "Nie wysłano wiadomości {} (próba {}): {}",
            email.getId(),
            email.getAttempts(),
            e.getMessage());
      }
    }
    return sent;
  }

  private MimeMessage message(JavaMailSender sender, OutboxEmail email) throws MessagingException {
    MimeMessage message = sender.createMimeMessage();
    MimeMessageHelper helper = new MimeMessageHelper(message, StandardCharsets.UTF_8.name());
    helper.setFrom(properties.mailFrom());
    helper.setTo(email.getRecipient());
    helper.setSubject(email.getSubject());
    helper.setText(email.getBody(), false);
    if (email.getUnsubscribeUrl() != null) {
      // RFC 8058: klient poczty wypisuje jednym kliknięciem (POST bez logowania).
      message.setHeader("List-Unsubscribe", "<" + email.getUnsubscribeUrl() + ">");
      message.setHeader("List-Unsubscribe-Post", "List-Unsubscribe=One-Click");
    }
    return message;
  }
}
