package pl.koder95.incydentariusz.incident;

import java.util.Set;

/**
 * Zakres ukrytych szczegółów (R-INC-8), które widzi oglądający. Jawne szczegóły widzą wszyscy.
 *
 * @param all czy oglądający widzi ukryte szczegóły każdej organizacji
 * @param organizationIds organizacje, których ukryte szczegóły widzi
 */
public record DetailsScope(boolean all, Set<Long> organizationIds) {

  /** Tylko szczegóły jawne, jak dla gościa. */
  public static final DetailsScope PUBLIC = new DetailsScope(false, Set.of());

  public DetailsScope {
    organizationIds = Set.copyOf(organizationIds);
  }
}
