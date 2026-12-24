package pl.koder95.incydentariusz.user;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;

/**
 * Wysyła wiadomości o bezpieczeństwie konta w tle: czas odpowiedzi serwisu nie może zdradzać, że
 * konto istnieje. Nie korzysta z kolejki e-maili, bo link do hasła leżałby w niej jawnie (R-SEC-4).
 */
@Component
class AccountMailer {

  private static final Logger log = LoggerFactory.getLogger(AccountMailer.class);

  private final ObjectProvider<JavaMailSender> mailSender;
  private final IncydentariuszProperties properties;

  AccountMailer(ObjectProvider<JavaMailSender> mailSender, IncydentariuszProperties properties) {
    this.mailSender = mailSender;
    this.properties = properties;
  }

  @TransactionalEventListener
  void send(AccountMail mail) {
    Thread.startVirtualThread(() -> deliver(mail));
  }

  private void deliver(AccountMail mail) {
    JavaMailSender sender = mailSender.getIfAvailable();
    if (sender == null) {
      log.warn("Brak serwera SMTP (spring.mail.host): nie wysłano „{}”.", mail.subject());
      return;
    }
    SimpleMailMessage message = new SimpleMailMessage();
    message.setFrom(properties.mailFrom());
    message.setTo(mail.email());
    message.setSubject(mail.subject());
    message.setText(mail.text());
    try {
      sender.send(message);
    } catch (MailException e) {
      log.warn("Nie udało się wysłać „{}”: {}", mail.subject(), e.getMessage());
    }
  }
}
