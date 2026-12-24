package pl.koder95.incydentariusz.web.view;

import java.util.List;

/**
 * Modele widoków dla szablonów Mustache. Są płaskie i gotowe do wyświetlenia (daty jako tekst,
 * statusy jako {@link Chip}), bo Mustache nie ma logiki ani formatowania.
 */
public final class Views {

  private Views() {}

  /** Element okruszków nawigacyjnych; {@code url == null} oznacza bieżącą stronę. */
  public record Crumb(String label, String url) {}

  /** Opcja listy wyboru z zaznaczeniem. */
  public record Option(String value, String label, boolean selected) {}

  /** Zakładka z adresem i stanem aktywności. */
  public record Tab(String label, String url, boolean active, Integer count) {}

  /**
   * Załącznik w panelu organizacji.
   *
   * @param url adres pobierania
   * @param canDelete czy oglądający może go usunąć
   */
  public record AttachmentRow(
      String url,
      String name,
      String format,
      String size,
      String sha256,
      String author,
      String at,
      String incidentId,
      boolean canDelete) {}

  /**
   * Checklista zadania w incydencie.
   *
   * @param effect skutek ukończenia; {@code null}, gdy nic się nie stanie
   * @param progress np. „1 z 3”; {@code null} w „Moich zadaniach”, gdzie widać tylko nieodhaczone
   */
  public record ChecklistView(
      String name,
      String assignees,
      String effect,
      String progress,
      boolean canCheck,
      List<ChecklistStep> steps) {}

  /**
   * Krok checklisty.
   *
   * @param url adres odhaczania
   * @param effect skutek odhaczenia; {@code null}, gdy nic się nie stanie
   * @param version akcje widziane przez oglądającego
   * @param info kto i kiedy odhaczył
   */
  public record ChecklistStep(
      String url, String text, String effect, String version, boolean checked, String info) {}

  public record Org(
      String slug,
      String code,
      String name,
      String description,
      String website,
      boolean verified,
      boolean reserved,
      int incidentCount,
      int projectCount,
      String managedBy) {}

  public record Group(
      String orgSlug,
      String slug,
      String code,
      String name,
      String description,
      int incidentCount,
      boolean archived) {}

  public record Project(
      String orgSlug, String slug, String name, String repoUrl, int incidentCount) {}

  public record Incident(
      String publicId,
      String title,
      String summary,
      Chip severity,
      Chip status,
      String orgSlug,
      String orgName,
      String groupSlug,
      String groupName,
      String detectedAt,
      String updatedAt,
      List<String> categories,
      List<String> affected,
      int vulnerabilityCount,
      String origin) {}

  /**
   * Dzień osi czasu z wpisami.
   *
   * @param date dzień do pokazania
   * @param dateInput ten sam dzień jako wartość pola daty
   */
  public record TimelineDay(String date, String dateInput, List<TimelineEntry> entries) {}

  /**
   * Wpis osi czasu; {@code at} to godzina, pusta, gdy nie jest znana; {@code text} to bezpieczny
   * HTML, {@code formKey} wskazuje okno edycji.
   */
  public record TimelineEntry(String formKey, String at, Chip type, String text, String author) {}

  /**
   * Wskaźnik kompromitacji; wartość jest zawsze pokazywana jako tekst, nigdy jako link do
   * wskazanego adresu. {@code searchUrl} prowadzi do incydentów z tym samym wskaźnikiem.
   */
  public record Ioc(String formKey, String type, String value, String note, String searchUrl) {}

  public record Reference(String formKey, String label, String url) {}

  /**
   * CVE albo CWE na incydencie.
   *
   * @param linkId identyfikator podpięcia do formularzy; {@code null} dla wpisu z opublikowanego
   *     raportu
   * @param statusOptions stany do wyboru przy zmianie (bieżący i dozwolone przejścia); puste, gdy
   *     oglądający nie może zmieniać
   * @param projectOptions projekty organizacji do formularza edycji, z zaznaczonym bieżącym
   */
  public record VulnerabilityLink(
      String id,
      String kind,
      String title,
      String cvss,
      Chip status,
      String fixedVersion,
      String note,
      String project,
      Long linkId,
      List<Option> projectOptions,
      List<Option> statusOptions) {

    /** Wpis tylko do odczytu (raport). */
    public VulnerabilityLink(
        String id,
        String kind,
        String title,
        String cvss,
        Chip status,
        String fixedVersion,
        String note,
        String project) {
      this(id, kind, title, cvss, status, fixedVersion, note, project, null, List.of(), List.of());
    }

    public String url() {
      return "/" + kind.toLowerCase(java.util.Locale.ROOT) + "/" + id;
    }
  }

  /**
   * Pozycja historii zmian.
   *
   * @param number oznaczenie rewizji; {@code null} dla osób spoza zespołu
   * @param url strona z treścią rewizji; {@code null} dla osób spoza zespołu
   */
  public record Revision(String number, String at, String author, String change, String url) {}

  /**
   * Powiązany incydent.
   *
   * @param reason co jest wspólne, np. „wspólne IoC: 2, kategorie: 1”
   */
  public record RelatedIncident(String publicId, String title, String reason) {}

  public record IncidentDetail(
      Incident incident,
      String description,
      String impact,
      String rootCause,
      String recommendations,
      List<TimelineDay> timeline,
      List<Ioc> iocs,
      List<Reference> references,
      List<VulnerabilityLink> vulnerabilities,
      List<RelatedIncident> related,
      List<Revision> revisions,
      RemediationReport remediation,
      LeakedDataView leakedData) {

    /**
     * Najwyższa ocena CVSS spośród podpiętych CVE. CWE opisują słabości, a nie konkretne luki, więc
     * nie mają własnej oceny i nie biorą udziału w wyborze.
     *
     * @return ocena z identyfikatorem CVE, z którego pochodzi, albo {@code null}, gdy żadne
     *     podpięte CVE nie ma oceny
     */
    public CvssScore cvss() {
      return CvssScore.highest(vulnerabilities);
    }
  }

  /**
   * Ocena CVSS incydentu wyliczona z podpiętych CVE.
   *
   * @param score ocena, np. {@code 9.8}
   * @param source identyfikator CVE, z którego pochodzi ocena
   * @param url strona tego CVE
   */
  public record CvssScore(String score, String source, String url) {

    static CvssScore highest(List<VulnerabilityLink> links) {
      VulnerabilityLink best = null;
      java.math.BigDecimal bestScore = null;
      for (VulnerabilityLink link : links == null ? List.<VulnerabilityLink>of() : links) {
        java.math.BigDecimal score = parse(link);
        if (score != null && (bestScore == null || score.compareTo(bestScore) > 0)) {
          best = link;
          bestScore = score;
        }
      }
      return best == null ? null : new CvssScore(bestScore.toPlainString(), best.id(), best.url());
    }

    private static java.math.BigDecimal parse(VulnerabilityLink link) {
      if (!"CVE".equalsIgnoreCase(link.kind()) || link.cvss() == null || link.cvss().isBlank()) {
        return null;
      }
      try {
        return new java.math.BigDecimal(link.cvss().strip().replace(',', '.'));
      } catch (NumberFormatException e) {
        return null;
      }
    }
  }

  /**
   * Raport naprawczy w widoku.
   *
   * @param published czy raport jest opublikowany
   * @param publishedAt data publikacji
   * @param summary podsumowanie jako bezpieczny HTML
   * @param summaryMd podsumowanie w Markdown do formularza (tylko dla zespołu)
   * @param remediated wpisy usunięte
   * @param accepted wpisy nieusunięte z uzasadnieniem (ryzyko zaakceptowane, nie dotyczy)
   * @param open wpisy otwarte (podejrzewane, potwierdzone)
   * @param canManage czy oglądający prowadzi naprawę (widzi bieżący stan i formularze)
   * @param canPublish czy można teraz opublikować
   * @param blockedReason powód, dla którego nie można opublikować
   */
  public record RemediationReport(
      boolean published,
      String publishedAt,
      String summary,
      String summaryMd,
      List<VulnerabilityLink> remediated,
      List<VulnerabilityLink> accepted,
      List<VulnerabilityLink> open,
      boolean canManage,
      boolean canPublish,
      String blockedReason) {}

  public record Cve(
      String id,
      String title,
      String description,
      String cvss,
      String cvssVector,
      String published,
      String source,
      List<String> cwes,
      long incidentCount) {}

  public record Cwe(
      String id, String name, String description, String parent, long incidentCount) {}

  /**
   * Incydent widziany z perspektywy CVE/CWE: z jakim stanem naprawy jest podpięty.
   *
   * @param published czy stan pochodzi z opublikowanego raportu (dla zespołu: z bieżącej pracy)
   */
  public record LinkedIncident(
      Incident incident, Chip remediation, String fixedVersion, boolean published) {}

  /**
   * Strona listy z przejściami do sąsiednich stron.
   *
   * @param prevUrl adres poprzedniej strony albo {@code null}
   * @param nextUrl adres następnej strony albo {@code null}
   * @param label opis, np. „Strona 2 z 19”
   */
  public record Pager(String prevUrl, String nextUrl, String label) {}

  /** Organizacja prowadzona przez informatora. */
  public record InformantOrg(String slug, String code, String name) {}

  /**
   * Informator w rejestrze centrali.
   *
   * @param tokenIssued kiedy wydano token; {@code null}, gdy go unieważniono
   * @param lastSync ostatnie połączenie z centralą albo {@code null}
   */
  public record Informant(
      String code,
      String name,
      String operatorSlug,
      String operatorName,
      Chip status,
      List<InformantOrg> organizations,
      String tokenIssued,
      String created,
      String baseUrl,
      boolean reservedNumber,
      String lastSync) {}

  /**
   * Powiadomienie w skrzynce.
   *
   * @param url adres, który oznacza powiadomienie jako przeczytane i prowadzi do incydentu
   */
  public record Notification(
      String url,
      String incidentId,
      String title,
      String event,
      String status,
      String at,
      boolean unread,
      Chip severity) {}

  /**
   * Przycisk subskrypcji celu.
   *
   * @param url adres celu; formularz wysyła na {@code url/subscribe} albo {@code url/unsubscribe}
   * @param following czy zalogowane konto już subskrybuje
   * @param label napis przycisku, gdy nie subskrybuje
   * @param followingLabel napis przycisku, gdy subskrybuje
   */
  public record Follow(String url, boolean following, String label, String followingLabel) {}

  /**
   * Subskrypcja na liście w ustawieniach konta.
   *
   * @param url strona celu; {@code null}, gdy celu już nie ma
   * @param severities opcje progu ważności (pierwsza: wszystkie)
   * @param channels opcje kanału
   */
  public record Subscription(
      long id,
      String targetType,
      String targetLabel,
      String url,
      List<Option> severities,
      List<Option> channels) {}

  public record Category(
      String code, String name, String description, boolean dataLeak, List<Category> children) {}

  /** Rodzaje danych, których dotyczy wyciek; {@code note} może być {@code null}. */
  public record LeakedDataView(List<String> kinds, String note) {}

  /** Zastrzeżony slug; {@code releasable}: czy administrator może go zwolnić. */
  public record ReservedSlug(
      String slug, String owner, String reason, String since, boolean releasable) {}

  public record ModerationItem(String publicId, String title, String author, String submittedAt) {}

  /**
   * Konto w panelu.
   *
   * @param codes czy administrator może wyłączyć temu kontu weryfikację kodem
   * @param changeable czy można je wyłączyć lub włączyć
   */
  public record User(
      long id,
      String name,
      String email,
      String role,
      String since,
      boolean enabled,
      boolean codes,
      boolean changeable,
      boolean deletable) {}

  public record SeverityStat(Chip severity, int count) {}

  /** Tryb pracy instancji (centralny rejestr albo informator) pokazywany w stopce. */
  public record Instance(String mode, String label, String informantCode) {}

  /**
   * Stan synchronizacji informatora z centralą.
   *
   * @param informant numer nadany przez centralę albo {@code null}
   * @param missing czego brakuje w konfiguracji; {@code null}, gdy jest kompletna
   */
  public record SyncState(
      String informant,
      String centralUrl,
      boolean enabled,
      String missing,
      boolean sharesHidden,
      boolean sharesAttachments,
      String lastAttempt,
      String lastSuccess,
      String error,
      long waiting,
      List<SyncItem> queue) {}

  /** Incydent czekający na wysłanie. */
  public record SyncItem(String publicId, String title, int attempts, String error) {}

  /** Informator z czasem ostatniego połączenia, na stronie synchronizacji centrali. */
  public record SyncInformant(String code, String name, Chip status, String lastSync) {}

  /** Incydent odebrany od informatora. */
  public record ReceivedIncident(String publicId, String title, int revision, String at) {}

  /**
   * Cudzy incydent na liście.
   *
   * @param source instancja prowadząca; {@code null} dla osób spoza administracji
   */
  public record CentralRow(
      String publicId,
      String title,
      Chip severity,
      Chip status,
      String orgName,
      String groupName,
      String detectedAt,
      String source) {}

  /**
   * Cudzy incydent pobrany z centrali; pola tekstowe od {@code description} do {@code
   * recommendations} to bezpieczny HTML.
   *
   * @param url strona incydentu w centrali
   */
  public record CentralIncident(
      String publicId,
      String url,
      String title,
      Chip severity,
      Chip status,
      String orgName,
      String groupName,
      String projectName,
      String detectedAt,
      String updatedAt,
      List<String> categories,
      List<String> affected,
      String description,
      String impact,
      String rootCause,
      String recommendations,
      List<TimelineDay> timeline,
      List<Ioc> iocs,
      List<Reference> references,
      CentralReport report,
      LeakedDataView leakedData) {

    /** Czy jest co pokazać w sekcji diagnozy. */
    public boolean diagnosed() {
      return !(impact.isEmpty() && rootCause.isEmpty() && recommendations.isEmpty());
    }
  }

  /** Opublikowany raport naprawczy cudzego incydentu. */
  public record CentralReport(
      String publishedAt, String summary, List<VulnerabilityLink> vulnerabilities) {}
}
