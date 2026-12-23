package pl.koder95.incydentariusz.attachment;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import pl.koder95.incydentariusz.access.AccessPolicy;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.incident.DraftDeleted;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.user.AppUser;

/**
 * Załączniki incydentów (R-INC-11). Osoby spoza zespołu nie mogą się dowiedzieć, że istnieją:
 * odczyt musi poprzedzać {@link AccessPolicy#canSeeAttachments}, a zmianę {@link
 * AccessPolicy#canAttach}. Dodanie i usunięcie pliku nie zmienia publicznych danych incydentu, więc
 * nie ma go też w historii zmian.
 */
@Service
@Transactional
public class AttachmentService {

  /** Największy rozmiar pliku w bajtach. */
  public static final long MAX_SIZE = 10L * 1024 * 1024;

  /** Młodszy plik bez wpisu w bazie może być właśnie zapisywany. */
  static final Duration ORPHAN_AGE = Duration.ofHours(24);

  private static final int MAX_NAME = 200;
  private static final Logger log = LoggerFactory.getLogger(AttachmentService.class);

  private final AttachmentRepository attachments;
  private final AttachmentStorage storage;
  private final Clock clock;

  AttachmentService(AttachmentRepository attachments, AttachmentStorage storage, Clock clock) {
    this.attachments = attachments;
    this.storage = storage;
    this.clock = clock;
  }

  /**
   * Załączniki organizacji od najnowszych.
   *
   * @param incident tylko z tego incydentu; {@code null} oznacza wszystkie
   * @param text fragment nazwy pliku albo identyfikatora incydentu; pusty oznacza wszystkie
   */
  @Transactional(readOnly = true)
  public Page<Attachment> list(
      Organization organization, Incident incident, String text, Pageable pageable) {
    return attachments.search(
        organization.getId(),
        incident == null ? null : incident.getId(),
        text == null ? "" : text.strip(),
        pageable);
  }

  @Transactional(readOnly = true)
  public long count(Organization organization) {
    return attachments.countByIncidentOwnerOrganizationId(organization.getId());
  }

  /** Czy incydent ma co najmniej jeden załącznik. */
  @Transactional(readOnly = true)
  public boolean hasAny(Incident incident) {
    return attachments.existsByIncidentId(incident.getId());
  }

  /**
   * Zwraca załącznik organizacji.
   *
   * @throws ResourceNotFoundException gdy organizacja nie ma takiego załącznika
   */
  @Transactional(readOnly = true)
  public Attachment get(Organization organization, long id) {
    return attachments
        .findInOrganization(id, organization.getId())
        .orElseThrow(() -> new ResourceNotFoundException("Nie ma takiego załącznika."));
  }

  /**
   * Plik załącznika na wolumenie.
   *
   * @throws ResourceNotFoundException gdy pliku brakuje, np. po odtworzeniu samej bazy
   */
  public Path file(Attachment attachment) {
    Path file = storage.path(attachment.getStorageName());
    if (!Files.isRegularFile(file)) {
      log.error("Brak pliku załącznika {} na wolumenie.", attachment.getId());
      throw new ResourceNotFoundException("Brak pliku załącznika.");
    }
    return file;
  }

  /**
   * Dodaje załącznik do incydentu.
   *
   * @param originalName nazwa pliku u użytkownika
   * @throws RuleViolationException gdy plik jest pusty, za duży albo ma niedozwolony format
   */
  // Bez transakcji: zapis pliku bywa długi, a wpis w bazie to jedno polecenie.
  @Transactional(propagation = Propagation.SUPPORTS)
  public Attachment add(
      Incident incident, String originalName, InputStream content, AppUser author) {
    String fileName = cleanName(originalName);
    AttachmentStorage.Stored stored = storage.save(content, MAX_SIZE);
    try {
      AttachmentFormat format = AttachmentFormat.recognize(fileName, storage.path(stored.name()));
      return attachments.saveAndFlush(
          new Attachment(incident, stored, fileName, format, author, clock.instant()));
    } catch (DataIntegrityViolationException e) {
      storage.delete(stored.name());
      // Szkic usunięto w trakcie wysyłania pliku.
      throw new ResourceNotFoundException("Nie ma już tego incydentu.");
    } catch (IOException e) {
      storage.delete(stored.name());
      throw new UncheckedIOException("Nie udało się odczytać załącznika.", e);
    } catch (RuntimeException e) {
      storage.delete(stored.name());
      throw e;
    }
  }

  /** Usuwa załącznik razem z plikiem. */
  public void delete(Organization organization, long id) {
    Attachment attachment = get(organization, id);
    attachments.delete(attachment);
    deleteAfterCommit(List.of(attachment.getStorageName()));
  }

  /** Wpisy usuwa baza razem ze szkicem; tu znikają pliki. */
  @EventListener
  public void onDraftDeleted(DraftDeleted event) {
    deleteAfterCommit(attachments.storageNames(event.incidentId()));
  }

  /**
   * Usuwa pliki bez wpisu w bazie, które zostają po przerwanym zapisie. Gdy żaden plik nie ma
   * wpisu, niczego nie rusza: aplikacja jest pewnie podłączona do niewłaściwej bazy.
   *
   * @return liczba usuniętych plików
   */
  @Scheduled(initialDelayString = "PT10M", fixedDelayString = "PT24H")
  public int deleteOrphans() {
    List<String> names = storage.namesOlderThan(clock.instant().minus(ORPHAN_AGE));
    Set<String> known = new HashSet<>();
    for (int from = 0; from < names.size(); from += 1000) {
      known.addAll(attachments.known(names.subList(from, Math.min(from + 1000, names.size()))));
    }
    List<String> orphans = names.stream().filter(n -> !known.contains(n)).toList();
    if (orphans.isEmpty()) {
      return 0;
    }
    if (known.isEmpty()) {
      log.warn(
          "Żaden z {} plików załączników nie ma wpisu w bazie; niczego nie usunięto. Sprawdź, czy"
              + " baza i wolumen pochodzą z tej samej instancji.",
          orphans.size());
      return 0;
    }
    orphans.forEach(storage::delete);
    log.info("Usunięto {} plików załączników bez wpisu w bazie.", orphans.size());
    return orphans.size();
  }

  /**
   * Plik znika dopiero po zatwierdzeniu, żeby wycofana transakcja nie zostawiła wpisu bez pliku.
   */
  private void deleteAfterCommit(List<String> names) {
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            names.forEach(storage::delete);
          }
        });
  }

  /**
   * Nazwa bez ścieżki oraz znaków sterujących i niewidocznych (np. odwracających kierunek tekstu,
   * które pozwalają udawać inne rozszerzenie).
   */
  static String cleanName(String original) {
    String name = original == null ? "" : original;
    name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
    name = Normalizer.normalize(name, Normalizer.Form.NFC).replaceAll("\\p{C}", "").strip();
    if (name.isEmpty()) {
      throw new RuleViolationException("Plik nie ma nazwy.");
    }
    if (name.length() > MAX_NAME) {
      throw new RuleViolationException("Nazwa pliku może mieć najwyżej " + MAX_NAME + " znaków.");
    }
    return name;
  }
}
