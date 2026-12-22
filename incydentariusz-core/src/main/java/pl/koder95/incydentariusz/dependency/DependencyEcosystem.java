package pl.koder95.incydentariusz.dependency;

/** Ekosystem, z którego pochodzi zależność projektu. */
public enum DependencyEcosystem {
  MAVEN("Maven"),
  NPM("npm"),
  PYPI("PyPI"),
  NUGET("NuGet"),
  GO("Go"),
  CARGO("Cargo"),
  RUBYGEMS("RubyGems"),
  COMPOSER("Composer"),
  CONTAINER("Obraz kontenera"),
  SYSTEM("Pakiet systemowy"),
  OTHER("Inny");

  private final String label;

  DependencyEcosystem(String label) {
    this.label = label;
  }

  /** Nazwa do wyświetlenia. */
  public String label() {
    return label;
  }
}
