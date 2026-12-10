package pl.koder95.incydentariusz.organization;

import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.user.AppUser;

/**
 * Pilnuje zastrzeżonych slugów organizacji.
 *
 * <p>Slug jest zastrzeżony, gdy ma wpis w tabeli {@code reserved_slug} albo jest na liście {@code
 * incydentariusz.reserved-slugs}. Lista z konfiguracji chroni ACME i KDR także na instancji bez
 * połączenia z centralą. Zastrzeżonego slugu może użyć tylko jego właściciel. Gdy wpis nie wskazuje
 * właściciela, właścicielem jest konto właściciela serwisu.
 */
@Component
public class SlugPolicy {

  private final ReservedSlugRepository reservedSlugs;
  private final IncydentariuszProperties properties;

  SlugPolicy(ReservedSlugRepository reservedSlugs, IncydentariuszProperties properties) {
    this.reservedSlugs = reservedSlugs;
    this.properties = properties;
  }

  /**
   * Czy slug jest zastrzeżony.
   *
   * @param slug znormalizowany slug organizacji
   * @return {@code true}, gdy slug jest w bazie lub na liście z konfiguracji
   */
  public boolean isReserved(String slug) {
    return properties.reservedSlugs().contains(slug) || reservedSlugs.existsById(slug);
  }

  /**
   * Sprawdza, czy użytkownik może użyć slugu dla organizacji.
   *
   * @param slug znormalizowany slug organizacji
   * @param actor użytkownik wykonujący operację; {@code null} oznacza brak zalogowanego konta
   * @throws RuleViolationException gdy slug jest zastrzeżony dla kogoś innego
   */
  public void checkCanUse(String slug, AppUser actor) {
    Optional<ReservedSlug> reservation = reservedSlugs.findById(slug);
    if (reservation.isEmpty() && !properties.reservedSlugs().contains(slug)) {
      return;
    }
    AppUser owner = reservation.map(ReservedSlug::getOwner).orElse(null);
    boolean allowed =
        actor != null
            && (owner == null
                ? actor.isServiceOwner()
                : Objects.equals(owner.getId(), actor.getId()));
    if (!allowed) {
      throw new RuleViolationException(
          "Slug „%s” jest zastrzeżony i nie można go użyć.".formatted(slug.toUpperCase()));
    }
  }
}
