package pl.koder95.incydentariusz.web.mock;

import static pl.koder95.incydentariusz.incident.IncidentStatus.INVESTIGATING;
import static pl.koder95.incydentariusz.incident.IncidentStatus.MITIGATED;
import static pl.koder95.incydentariusz.incident.IncidentStatus.PUBLISHED;
import static pl.koder95.incydentariusz.incident.IncidentStatus.RESOLVED;
import static pl.koder95.incydentariusz.incident.Severity.CRITICAL;
import static pl.koder95.incydentariusz.incident.Severity.HIGH;
import static pl.koder95.incydentariusz.incident.Severity.INFORMATIONAL;
import static pl.koder95.incydentariusz.incident.Severity.LOW;
import static pl.koder95.incydentariusz.incident.Severity.MEDIUM;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Predicate;
import org.springframework.stereotype.Component;
import pl.koder95.incydentariusz.federation.InformantStatus;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.web.view.Chip;
import pl.koder95.incydentariusz.web.view.Views.Category;
import pl.koder95.incydentariusz.web.view.Views.Group;
import pl.koder95.incydentariusz.web.view.Views.Incident;
import pl.koder95.incydentariusz.web.view.Views.Informant;
import pl.koder95.incydentariusz.web.view.Views.Instance;
import pl.koder95.incydentariusz.web.view.Views.ModerationItem;
import pl.koder95.incydentariusz.web.view.Views.Org;
import pl.koder95.incydentariusz.web.view.Views.Project;
import pl.koder95.incydentariusz.web.view.Views.ReservedSlug;
import pl.koder95.incydentariusz.web.view.Views.SeverityStat;
import pl.koder95.incydentariusz.web.view.Views.SyncQueueItem;
import pl.koder95.incydentariusz.web.view.Views.SyncState;

/**
 * Dane przykładowe dla makiet (Etap 2). Organizacje, incydenty i informatorzy są fikcyjni; katalog
 * CVE/CWE zawiera prawdziwe, publiczne wpisy. W Etapie 3 zastąpią to serwisy modułu logiki.
 */
@Component
public class MockData {

  private final List<Org> orgs =
      List.of(
          new Org(
              "acme",
              "ACME",
              "ACME",
              "Slug zastrzeżony dla właściciela serwisu. Organizacja demonstracyjna.",
              "https://acme.example",
              true,
              true,
              3,
              2,
              null),
          new Org(
              "kdr",
              "KDR",
              "KDR",
              "Organizacja właściciela serwisu, operator informatorów INF-0001–INF-0010.",
              "https://kdr.example",
              true,
              true,
              2,
              1,
              null),
          new Org(
              "fbr",
              "FBR",
              "Fundacja Bezpieczny Region",
              "Operator informatora INF-0193 obsługującego lokalne organizacje.",
              "https://fbr.example",
              true,
              false,
              1,
              0,
              null),
          new Org(
              "or1",
              "OR1",
              "Stowarzyszenie OR1",
              "Organizacja prowadząca incydenty u informatora INF-0193.",
              "https://or1.example",
              false,
              false,
              1,
              1,
              "INF-0193"),
          new Org(
              "medx",
              "MEDX",
              "Szpital Miejski MEDX",
              "Placówka medyczna; incydenty przekazywane przez INF-0193.",
              "https://medx.example",
              true,
              false,
              1,
              1,
              "INF-0193"));

  private final List<Group> groups =
      List.of(
          new Group("acme", "web", "WEB", "Aplikacje webowe", "Sklep i portal klienta.", 2, false),
          new Group("acme", "infra", "INFRA", "Infrastruktura", "Serwery, sieć, VPN.", 1, false),
          new Group(
              "kdr", "inf", "INF", "Informatorzy", "Incydenty instancji informatorów.", 1, false),
          new Group("kdr", "sec", "SEC", "Bezpieczeństwo", "Incydenty własne KDR.", 1, false),
          new Group("fbr", "inf", "INF", "Informatorzy", "Incydenty instancji INF-0193.", 1, false),
          new Group("or1", "ops", "OPS", "Operacje", "Systemy wewnętrzne.", 1, false),
          new Group(
              "medx", "his", "HIS", "System szpitalny", "Rejestracja i dokumentacja.", 1, false),
          new Group("acme", "old", "OLD", "Archiwum 2024", "Grupa zarchiwizowana.", 0, true));

  private final List<Project> projects =
      List.of(
          new Project("acme", "shop", "Sklep internetowy", "https://git.example/acme/shop", 2),
          new Project("acme", "api", "API partnerów", "https://git.example/acme/api", 1),
          new Project(
              "kdr",
              "incydentariusz",
              "Incydentariusz",
              "https://github.com/koder95/incydentariusz",
              1),
          new Project("or1", "portal", "Portal członkowski", null, 1),
          new Project("medx", "rejestracja", "E-rejestracja", null, 1));

  private final List<Incident> incidents =
      List.of(
          incident(
              "INC-ACME-WEB-2026-0042",
              "Zdalne wykonanie kodu w sklepie przez podatną bibliotekę logowania",
              "Atakujący wykorzystał lookup JNDI w nagłówku User-Agent, uzyskując powłokę na"
                  + " serwerze aplikacji sklepu.",
              CRITICAL,
              MITIGATED,
              "acme",
              "ACME",
              "web",
              "Aplikacje webowe",
              "28.11.2026 09:14",
              "02.12.2026 16:40",
              List.of("Zdalne wykonanie kodu", "Łańcuch dostaw"),
              List.of("ACME / Sklep internetowy", "ACME / API partnerów"),
              3,
              null),
          incident(
              "INC-ACME-WEB-2026-0041",
              "Wyciek sesji z bramy VPN po przepełnieniu bufora",
              "Odczyt pamięci urządzenia brzegowego ujawnił tokeny sesji administratorów.",
              HIGH,
              RESOLVED,
              "acme",
              "ACME",
              "web",
              "Aplikacje webowe",
              "14.11.2026 22:03",
              "20.11.2026 11:12",
              List.of("Przejęcie sesji"),
              List.of("ACME"),
              1,
              null),
          incident(
              "INC-KDR-SEC-2026-0007",
              "Podejrzana zmiana w zależności narzędzi kompresji w obrazie CI",
              "Weryfikacja sum kontrolnych wykazała zmodyfikowany pakiet w obrazie budującym.",
              HIGH,
              INVESTIGATING,
              "kdr",
              "KDR",
              "sec",
              "Bezpieczeństwo",
              "01.12.2026 08:30",
              "04.12.2026 19:05",
              List.of("Łańcuch dostaw"),
              List.of("KDR / Incydentariusz"),
              1,
              null),
          incident(
              "INC-KDR-INF-2026-0001",
              "Rotacja tokenu informatora INF-0004 po wycieku w logach",
              "Token dostępowy informatora trafił do publicznego logu CI; unieważniono go po 12"
                  + " minutach.",
              MEDIUM,
              RESOLVED,
              "kdr",
              "KDR",
              "inf",
              "Informatorzy",
              "22.10.2026 13:47",
              "22.10.2026 14:30",
              List.of("Wyciek poświadczeń"),
              List.of("KDR"),
              1,
              null),
          incident(
              "INC-OR1-OPS-2026-0003",
              "Phishing z podszyciem pod zarząd stowarzyszenia",
              "Kampania e-mail z linkiem do fałszywego panelu logowania; 2 osoby podały hasła.",
              MEDIUM,
              PUBLISHED,
              "or1",
              "Stowarzyszenie OR1",
              "ops",
              "Operacje",
              "03.12.2026 10:21",
              "03.12.2026 18:00",
              List.of("Phishing", "Wyciek poświadczeń"),
              List.of("Stowarzyszenie OR1 / Portal członkowski"),
              0,
              "INF-0193"),
          incident(
              "INC-MEDX-HIS-2026-0012",
              "Wstrzyknięcie SQL w wyszukiwarce e-rejestracji",
              "Parametr wyszukiwania lekarza pozwalał na odczyt tabel słownikowych.",
              HIGH,
              RESOLVED,
              "medx",
              "Szpital Miejski MEDX",
              "his",
              "System szpitalny",
              "18.09.2026 07:55",
              "30.09.2026 12:00",
              List.of("Wstrzyknięcie kodu"),
              List.of("Szpital Miejski MEDX / E-rejestracja"),
              1,
              "INF-0193"),
          incident(
              "INC-ACME-INFRA-2026-0005",
              "Skan portów z sieci partnera",
              "Zautomatyzowany skan wykryty przez IDS; brak skutków.",
              LOW,
              RESOLVED,
              "acme",
              "ACME",
              "infra",
              "Infrastruktura",
              "05.08.2026 03:12",
              "05.08.2026 09:00",
              List.of("Rekonesans"),
              List.of("ACME"),
              0,
              null),
          incident(
              "INC-FBR-INF-2026-0002",
              "Przerwa w synchronizacji INF-0193 z centralą",
              "Wygaśnięcie certyfikatu TLS zatrzymało wysyłkę na 6 godzin; kolejka nadrobiona.",
              INFORMATIONAL,
              RESOLVED,
              "fbr",
              "Fundacja Bezpieczny Region",
              "inf",
              "Informatorzy",
              "11.11.2026 00:00",
              "11.11.2026 06:10",
              List.of("Dostępność"),
              List.of("Fundacja Bezpieczny Region"),
              0,
              "INF-0193"));

  private final List<Informant> informants =
      List.of(
          new Informant(
              "INF-0001",
              "Instancja główna KDR",
              "kdr",
              "KDR",
              Chip.of(InformantStatus.ACTIVE),
              List.of("KDR", "ACME"),
              "5 min temu",
              "https://inf1.kdr.example",
              true),
          new Informant(
              "INF-0004",
              "KDR – laboratorium",
              "kdr",
              "KDR",
              Chip.of(InformantStatus.SUSPENDED),
              List.of(),
              "22.10.2026 13:59",
              "https://lab.kdr.example",
              true),
          new Informant(
              "INF-0011",
              "Pierwszy informator publiczny",
              "acme",
              "ACME",
              Chip.of(InformantStatus.PENDING),
              List.of(),
              "nigdy",
              "https://inf.acme.example",
              false),
          new Informant(
              "INF-0193",
              "Informator Bezpieczny Region",
              "fbr",
              "Fundacja Bezpieczny Region",
              Chip.of(InformantStatus.ACTIVE),
              List.of("Fundacja Bezpieczny Region", "Stowarzyszenie OR1", "Szpital Miejski MEDX"),
              "2 min temu",
              "https://inf.fbr.example",
              false));

  private static Incident incident(
      String id,
      String title,
      String summary,
      Severity severity,
      IncidentStatus status,
      String orgSlug,
      String orgName,
      String groupSlug,
      String groupName,
      String detected,
      String updated,
      List<String> categories,
      List<String> affected,
      int vulnerabilities,
      String origin) {
    return new Incident(
        id,
        title,
        summary,
        Chip.of(severity),
        Chip.of(status),
        orgSlug,
        orgName,
        groupSlug,
        groupName,
        detected,
        updated,
        categories,
        affected,
        vulnerabilities,
        origin);
  }

  // ---------- Instancja ----------

  public Instance instance() {
    return new Instance("CENTRAL", "Centralny rejestr", null);
  }

  // ---------- Incydenty ----------

  public List<Incident> incidents() {
    return incidents;
  }

  public List<Incident> incidents(String q, String severity, String status, String org) {
    Predicate<Incident> filter = i -> true;
    if (has(q)) {
      String needle = q.toLowerCase(Locale.ROOT);
      filter =
          filter.and(i ->
              i.publicId().toLowerCase(Locale.ROOT).contains(needle)
                  || i.title().toLowerCase(Locale.ROOT).contains(needle)
                  || i.summary().toLowerCase(Locale.ROOT).contains(needle));
    }
    if (has(severity)) {
      String label = Chip.of(Severity.valueOf(severity)).label();
      filter = filter.and(i -> i.severity().label().equals(label));
    }
    if (has(status)) {
      String label = Chip.of(IncidentStatus.valueOf(status)).label();
      filter = filter.and(i -> i.status().label().equals(label));
    }
    if (has(org)) {
      filter = filter.and(i -> i.orgSlug().equals(org));
    }
    return incidents.stream().filter(filter).toList();
  }

  public Optional<Incident> incident(String publicId) {
    return incidents.stream().filter(i -> i.publicId().equalsIgnoreCase(publicId)).findFirst();
  }

  public List<Incident> incidentsOfOrg(String orgSlug) {
    return incidents.stream().filter(i -> i.orgSlug().equals(orgSlug)).toList();
  }

  public List<Incident> incidentsOfGroup(String orgSlug, String groupSlug) {
    return incidents.stream()
        .filter(i -> i.orgSlug().equals(orgSlug) && i.groupSlug().equals(groupSlug))
        .toList();
  }

  public List<SeverityStat> severityStats() {
    return Arrays.stream(Severity.values())
        .map(s ->
            new SeverityStat(
                Chip.of(s),
                (int) incidents.stream().filter(i -> i.severity().equals(Chip.of(s))).count()))
        .toList();
  }

  // ---------- Organizacje ----------

  public List<Org> orgs() {
    return orgs;
  }

  public Optional<Org> org(String slug) {
    return orgs.stream().filter(o -> o.slug().equalsIgnoreCase(slug)).findFirst();
  }

  public List<Group> groupsOf(String orgSlug) {
    return groups.stream().filter(g -> g.orgSlug().equals(orgSlug)).toList();
  }

  public Optional<Group> group(String orgSlug, String slug) {
    return groupsOf(orgSlug).stream().filter(g -> g.slug().equalsIgnoreCase(slug)).findFirst();
  }

  public List<Project> projectsOf(String orgSlug) {
    return projects.stream().filter(p -> p.orgSlug().equals(orgSlug)).toList();
  }

  public Optional<Project> project(String orgSlug, String slug) {
    return projectsOf(orgSlug).stream().filter(p -> p.slug().equalsIgnoreCase(slug)).findFirst();
  }

  // ---------- Informatorzy ----------

  public List<Informant> informants() {
    return informants;
  }

  public Optional<Informant> informant(String code) {
    return informants.stream().filter(i -> i.code().equalsIgnoreCase(code)).findFirst();
  }

  public List<Informant> informantsOf(String orgSlug) {
    return informants.stream().filter(i -> i.operatorSlug().equals(orgSlug)).toList();
  }

  public List<Incident> incidentsFrom(String informantCode) {
    return incidents.stream().filter(i -> informantCode.equals(i.origin())).toList();
  }

  // ---------- Słowniki i administracja ----------

  public List<Category> categories() {
    return List.of(
        new Category(
            "ACCESS",
            "Uzyskanie dostępu",
            "Pierwszy dostęp do zasobów.",
            List.of(
                new Category(
                    "PHISHING", "Phishing", "Socjotechnika przez e-mail i SMS.", List.of()),
                new Category(
                    "CRED-LEAK", "Wyciek poświadczeń", "Hasła, tokeny, klucze.", List.of()),
                new Category(
                    "SESSION", "Przejęcie sesji", "Kradzież lub odtworzenie sesji.", List.of()))),
        new Category(
            "EXEC",
            "Wykonanie kodu",
            "Uruchomienie kodu atakującego.",
            List.of(
                new Category(
                    "RCE", "Zdalne wykonanie kodu", "RCE w usługach sieciowych.", List.of()),
                new Category(
                    "INJECTION",
                    "Wstrzyknięcie kodu",
                    "SQL, EL, polecenia systemowe.",
                    List.of()))),
        new Category(
            "SUPPLY", "Łańcuch dostaw", "Zależności, obrazy, narzędzia budowania.", List.of()),
        new Category("RECON", "Rekonesans", "Skanowanie i zbieranie informacji.", List.of()),
        new Category("AVAIL", "Dostępność", "Awarie i ataki na dostępność.", List.of()));
  }

  public List<ReservedSlug> reservedSlugs() {
    return List.of(
        new ReservedSlug("ACME", "Właściciel serwisu", "Organizacja demonstracyjna", "01.12.2026"),
        new ReservedSlug(
            "KDR", "Właściciel serwisu", "Organizacja właściciela, INF-0001–0010", "01.12.2026"));
  }

  public List<ModerationItem> moderationQueue() {
    return List.of(
        new ModerationItem(
            "INC-OR1-OPS-2026-0004",
            "Nieautoryzowane logowanie do CRM",
            "anna.k",
            "04.12.2026 21:10"),
        new ModerationItem(
            "INC-ACME-WEB-2026-0043",
            "XSS w formularzu kontaktowym",
            "reporter-7",
            "05.12.2026 08:02"));
  }

  public SyncState syncState() {
    return new SyncState(
        "INFORMANT",
        "INF-0193",
        "https://rejestr.example",
        true,
        "2 min temu",
        "2 min temu",
        18_452,
        2,
        null,
        List.of(
            new SyncQueueItem("Incydent", "INC-OR1-OPS-2026-0003 (rew. 3)", "Oczekuje", 0, null),
            new SyncQueueItem(
                "Raport naprawczy",
                "INC-MEDX-HIS-2026-0012",
                "Ponowienie",
                2,
                "HTTP 503 z centrali")));
  }

  private static boolean has(String value) {
    return value != null && !value.isBlank();
  }
}
