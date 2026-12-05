package pl.koder95.incydentariusz.incident;

/** Cykl życia incydentu. Publicznie widoczne są wszystkie statusy poza {@link #DRAFT}. */
public enum IncidentStatus {
  DRAFT,
  PUBLISHED,
  INVESTIGATING,
  MITIGATED,
  RESOLVED,
  REJECTED;

  public boolean isPublic() {
    return this != DRAFT;
  }
}
