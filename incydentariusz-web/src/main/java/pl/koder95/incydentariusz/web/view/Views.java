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

  public record TimelineEntry(String at, Chip type, String text, String author) {}

  public record Ioc(String type, String value, String note) {}

  public record Reference(String label, String url) {}

  public record VulnerabilityLink(
      String id,
      String kind,
      String title,
      String cvss,
      Chip status,
      String fixedVersion,
      String note,
      String project) {
    public String url() {
      return "/" + kind.toLowerCase(java.util.Locale.ROOT) + "/" + id;
    }
  }

  public record Revision(int number, String at, String author, String change) {}

  public record IncidentDetail(
      Incident incident,
      String description,
      String impact,
      String rootCause,
      String recommendations,
      List<TimelineEntry> timeline,
      List<Ioc> iocs,
      List<Reference> references,
      List<VulnerabilityLink> vulnerabilities,
      List<Incident> related,
      List<Revision> revisions,
      RemediationReport remediation) {}

  public record RemediationReport(
      boolean published,
      String publishedAt,
      String summary,
      List<VulnerabilityLink> remediated,
      List<VulnerabilityLink> accepted,
      List<VulnerabilityLink> open,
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
      int incidentCount) {}

  public record Cwe(String id, String name, String description, String parent, int incidentCount) {}

  /** Incydent widziany z perspektywy CVE/CWE: z jakim stanem naprawy jest podpięty. */
  public record LinkedIncident(Incident incident, Chip remediation, String fixedVersion) {}

  public record Informant(
      String code,
      String name,
      String operatorSlug,
      String operatorName,
      Chip status,
      List<String> organizations,
      String lastSync,
      String baseUrl,
      boolean reservedNumber) {}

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

  public record Category(String code, String name, String description, List<Category> children) {}

  public record ReservedSlug(String slug, String owner, String reason, String since) {}

  public record ModerationItem(String publicId, String title, String author, String submittedAt) {}

  public record User(String name, String email, String role, String since, boolean enabled) {}

  public record SeverityStat(Chip severity, int count) {}

  /** Tryb pracy instancji (centralny rejestr albo informator) pokazywany w stopce. */
  public record Instance(String mode, String label, String informantCode) {}

  public record SyncQueueItem(
      String entity, String key, String status, int attempts, String error) {}

  public record SyncState(
      String mode,
      String informantCode,
      String centralUrl,
      boolean enabled,
      String lastPull,
      String lastPush,
      long cursor,
      int pending,
      String lastError,
      List<SyncQueueItem> queue) {}
}
