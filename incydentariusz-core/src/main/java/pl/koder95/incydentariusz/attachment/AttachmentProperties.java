package pl.koder95.incydentariusz.attachment;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Ustawienia załączników.
 *
 * @param dir katalog na pliki; w produkcji podpięty wolumen
 */
@ConfigurationProperties("incydentariusz.attachments")
public record AttachmentProperties(@DefaultValue("data/attachments") String dir) {}
