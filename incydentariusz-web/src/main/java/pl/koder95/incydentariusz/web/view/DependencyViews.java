package pl.koder95.incydentariusz.web.view;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import pl.koder95.incydentariusz.dependency.DependencyVulnerability;
import pl.koder95.incydentariusz.dependency.ProjectDependency;
import pl.koder95.incydentariusz.vulnerability.VulnerabilityKind;
import pl.koder95.incydentariusz.web.view.Views.Option;

/** Widoki zależności projektu; tylko dla osób z prawem do zależności (R-DEP-3). */
public final class DependencyViews {

  private DependencyViews() {}

  /**
   * Zależność z podpiętymi CVE/CWE.
   *
   * @param url strona zależności
   * @param purl identyfikator purl albo {@code null}
   */
  public record Row(
      long id,
      String url,
      String ecosystem,
      String name,
      String version,
      String purl,
      List<Entry> entries) {}

  /**
   * CVE albo CWE zależności.
   *
   * @param ref identyfikator CVE albo CWE
   * @param catalogUrl strona wpisu w katalogu; {@code null}, gdy katalog go nie pokazuje
   * @param statusOptions bieżący stan i dozwolone przejścia
   */
  public record Entry(
      long linkId,
      String ref,
      String catalogUrl,
      String title,
      String cvss,
      Chip status,
      String fixedVersion,
      String note,
      List<Option> statusOptions) {}

  /**
   * Podpowiedź przy incydencie: zależność z tym samym CVE.
   *
   * @param cve wspólne CVE
   * @param url strona zależności
   */
  public record Hint(
      String cve,
      String url,
      String project,
      String name,
      String version,
      Chip status,
      String fixedVersion) {}

  /** Buduje widok zależności; {@code visibleCves} to CVE, które oglądający widzi w katalogu. */
  public static Row row(
      ProjectDependency d,
      String listUrl,
      List<DependencyVulnerability> entries,
      Set<String> visibleCves) {
    return new Row(
        d.getId(),
        listUrl + "/" + d.getId(),
        d.getEcosystem().label(),
        d.getName(),
        d.getVersion(),
        d.getPurl(),
        entries.stream().map(v -> entry(v, visibleCves)).toList());
  }

  private static Entry entry(DependencyVulnerability v, Set<String> visibleCves) {
    List<Option> options = new ArrayList<>();
    options.add(new Option(v.getStatus().name(), v.getStatus().label(), true));
    v.getStatus().allowedTransitions().stream()
        .sorted()
        .forEach(s -> options.add(new Option(s.name(), s.label(), false)));
    boolean inCatalog = v.getKind() == VulnerabilityKind.CWE || visibleCves.contains(v.getRefId());
    return new Entry(
        v.getId(),
        v.getRefId(),
        inCatalog ? "/" + v.getKind().name().toLowerCase(Locale.ROOT) + "/" + v.getRefId() : null,
        v.getTitle(),
        RemediationViews.score(v.getCvssScore()),
        Chip.of(v.getStatus()),
        v.getFixedVersion(),
        v.getNote(),
        options);
  }

  /** Podpowiedź dla zespołu incydentu. */
  public static Hint hint(DependencyVulnerability v, String listUrl) {
    ProjectDependency d = v.getDependency();
    return new Hint(
        v.getRefId(),
        listUrl + "/" + d.getId(),
        d.getProject().getName(),
        d.getName(),
        d.getVersion(),
        Chip.of(v.getStatus()),
        v.getFixedVersion());
  }
}
