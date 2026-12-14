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
 * Wysyła link potwierdzający po zapisaniu konta. Gdy wysyłka się nie uda, użytkownik może
 * zarejestrować się ponownie tym samym adresem i dostanie nowy link.
 */
@Component
class VerificationMailer {

  private static final Logger log = LoggerFactory.getLogger(VerificationMailer.class);

  private final ObjectProvider<JavaMailSender> mailSender;
  private final IncydentariuszProperties properties;

  VerificationMailer(
      ObjectProvider<JavaMailSender> mailSender, IncydentariuszProperties properties) {
    this.mailSender = mailSender;
    this.properties = properties;
  }

  @TransactionalEventListener
  void send(VerificationMailRequested request) {
    JavaMailSender sender = mailSender.getIfAvailable();
    if (sender == null) {
      log.warn("Brak serwera SMTP (spring.mail.host): link potwierdzający nie został wysłany.");
      return;
    }
    SimpleMailMessage message = new SimpleMailMessage();
    message.setFrom(properties.mailFrom());
    message.setTo(request.email());
    message.setSubject("Potwierdź adres e-mail w Incydentariuszu");
    message.setText(
        """
        Cześć, %s!

        Aby aktywować konto w Incydentariuszu, otwórz link (ważny 24 godziny):

        %s

        Jeśli to nie Ty zakładasz to konto, zignoruj tę wiadomość.
        """
            .formatted(request.displayName(), request.link()));
    try {
      sender.send(message);
    } catch (MailException e) {
      log.warn("Nie udało się wysłać linku potwierdzającego: {}", e.getMessage());
    }
  }
}
