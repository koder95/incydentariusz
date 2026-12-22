package pl.koder95.incydentariusz.organization;

import java.time.Clock;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.common.Slugs;
import pl.koder95.incydentariusz.user.AppUser;

/** Zarządzanie zastrzeżonymi slugami organizacji (w aplikacji tylko dla administratora). */
@Service
@Transactional
public class ReservedSlugService {

  private static final int REASON_LENGTH = 300;

  private final ReservedSlugRepository reservedSlugs;
  private final OrganizationRepository organizations;
  private final IncydentariuszProperties properties;
  private final Clock clock;

  ReservedSlugService(
      ReservedSlugRepository reservedSlugs,
      OrganizationRepository organizations,
      IncydentariuszProperties properties,
      Clock clock) {
    this.reservedSlugs = reservedSlugs;
    this.organizations = organizations;
    this.properties = properties;
    this.clock = clock;
  }

  /**
   * Zastrzega slug dla wskazanego właściciela.
   *
   * @param slug slug organizacji
   * @param owner właściciel; {@code null} oznacza właściciela serwisu
   * @param reason powód, opcjonalny
   * @return zastrzeżenie
   * @throws RuleViolationException gdy slug jest już zastrzeżony albo używa go organizacja innego
   *     właściciela
   */
  public ReservedSlug reserve(String slug, AppUser owner, String reason) {
    String note = reason == null || reason.isBlank() ? null : reason.strip();
    if (note != null && note.length() > REASON_LENGTH) {
      throw new RuleViolationException("Powód może mieć najwyżej " + REASON_LENGTH + " znaków.");
    }
    String normalized = Slugs.requireIdPart(slug);
    if (reservedSlugs.existsById(normalized)) {
      throw new RuleViolationException("Slug „%s” jest już zastrzeżony.".formatted(slug));
    }
    organizations
        .findBySlug(normalized)
        .ifPresent(organization -> {
          Long orgOwner = organization.getOwner() == null ? null : organization.getOwner().getId();
          Long newOwner = owner == null ? null : owner.getId();
          if (!Objects.equals(orgOwner, newOwner)) {
            throw new RuleViolationException(
                "Slug „%s” należy do organizacji innego właściciela.".formatted(slug));
          }
        });
    return reservedSlugs.save(new ReservedSlug(normalized, owner, note, clock.instant()));
  }

  /**
   * Zdejmuje zastrzeżenie.
   *
   * @param slug slug organizacji
   * @throws RuleViolationException gdy slug jest zastrzeżony na stałe ({@link #isPermanent})
   */
  public void release(String slug) {
    String normalized = Slugs.normalize(slug);
    ReservedSlug reservation =
        reservedSlugs
            .findById(normalized == null ? "" : normalized)
            .orElseThrow(() ->
                new ResourceNotFoundException("Slug „%s” nie jest zastrzeżony.".formatted(slug)));
    if (isPermanent(normalized)) {
      throw new RuleViolationException(
          "Slug „%s” jest zastrzeżony na stałe.".formatted(reservation.getSlug().toUpperCase()));
    }
    reservedSlugs.delete(reservation);
  }

  /** Czy slug jest na liście {@code incydentariusz.reserved-slugs}, więc nie można go zwolnić. */
  public boolean isPermanent(String slug) {
    return properties.reservedSlugs().contains(slug);
  }

  /** Wszystkie zastrzeżenia z bazy w kolejności alfabetycznej. */
  @Transactional(readOnly = true)
  public List<ReservedSlug> list() {
    return reservedSlugs.findAllByOrderBySlugAsc();
  }
}
