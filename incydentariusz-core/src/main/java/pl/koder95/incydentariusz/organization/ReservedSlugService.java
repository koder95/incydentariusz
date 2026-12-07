package pl.koder95.incydentariusz.organization;

import java.time.Clock;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.common.Slugs;
import pl.koder95.incydentariusz.user.AppUser;

/** Zarządzanie zastrzeżonymi slugami organizacji (w aplikacji tylko dla administratora). */
@Service
@Transactional
public class ReservedSlugService {

  private final ReservedSlugRepository reservedSlugs;
  private final OrganizationRepository organizations;
  private final Clock clock;

  ReservedSlugService(
      ReservedSlugRepository reservedSlugs, OrganizationRepository organizations, Clock clock) {
    this.reservedSlugs = reservedSlugs;
    this.organizations = organizations;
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
    return reservedSlugs.save(new ReservedSlug(normalized, owner, reason, clock.instant()));
  }

  /**
   * Zdejmuje zastrzeżenie. Slugi z {@code incydentariusz.reserved-slugs} pozostają chronione.
   *
   * @param slug slug organizacji
   */
  public void release(String slug) {
    String normalized = Slugs.normalize(slug);
    ReservedSlug reservation =
        reservedSlugs
            .findById(normalized == null ? "" : normalized)
            .orElseThrow(() ->
                new ResourceNotFoundException("Slug „%s” nie jest zastrzeżony.".formatted(slug)));
    reservedSlugs.delete(reservation);
  }

  /** Wszystkie zastrzeżenia z bazy w kolejności alfabetycznej. */
  @Transactional(readOnly = true)
  public List<ReservedSlug> list() {
    return reservedSlugs.findAllByOrderBySlugAsc();
  }
}
