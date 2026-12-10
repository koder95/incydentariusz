package pl.koder95.incydentariusz.organization;

/** Rola członka organizacji. Każda kolejna obejmuje uprawnienia poprzednich. */
public enum MemberRole {

  /** Zgłaszający: tworzy szkice incydentów organizacji i poprawia własne szkice. */
  REPORTER,

  /** Analityk: edytuje i publikuje incydenty organizacji, zmienia ich status. */
  ANALYST,

  /** Zarządca: grupy incydentów, projekty i członkowie organizacji. */
  MANAGER;

  /** Czy ta rola obejmuje uprawnienia roli {@code other}. */
  public boolean includes(MemberRole other) {
    return compareTo(other) >= 0;
  }
}
