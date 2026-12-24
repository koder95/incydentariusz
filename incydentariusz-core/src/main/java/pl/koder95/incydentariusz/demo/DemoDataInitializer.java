package pl.koder95.incydentariusz.demo;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.Year;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.LegalProperties;
import pl.koder95.incydentariusz.dependency.DependencyDetails;
import pl.koder95.incydentariusz.dependency.DependencyEcosystem;
import pl.koder95.incydentariusz.dependency.DependencyService;
import pl.koder95.incydentariusz.incident.DiagnosisService;
import pl.koder95.incydentariusz.incident.IncidentDetails;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.incident.IncidentRepository;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.incident.IocType;
import pl.koder95.incydentariusz.incident.LeakedData;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.incident.TimelineEntryType;
import pl.koder95.incydentariusz.organization.IncidentGroup;
import pl.koder95.incydentariusz.organization.MemberRole;
import pl.koder95.incydentariusz.organization.MembershipService;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.project.Project;
import pl.koder95.incydentariusz.task.TaskAction;
import pl.koder95.incydentariusz.task.TaskDetails;
import pl.koder95.incydentariusz.task.TaskService;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;
import pl.koder95.incydentariusz.user.Role;
import pl.koder95.incydentariusz.vulnerability.IncidentVulnerability;
import pl.koder95.incydentariusz.vulnerability.IncidentVulnerabilityRepository;
import pl.koder95.incydentariusz.vulnerability.RemediationService;
import pl.koder95.incydentariusz.vulnerability.RemediationStatus;

/**
 * Zakłada fikcyjne dane demonstracyjne przy pustej bazie, gdy {@code incydentariusz.demo-data} jest
 * włączone (profil {@code dev}). Identyfikatory incydentów są stałe, bo odwołują się do nich testy.
 */
@Component
@Order(10)
@ConditionalOnBooleanProperty("incydentariusz.demo-data")
class DemoDataInitializer implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoDataInitializer.class);

  /** Hasło kont demonstracyjnych; dane demonstracyjne służą tylko do lokalnego rozwoju. */
  static final String DEMO_PASSWORD = "demo-haslo-dev";

  private final OrganizationService organizations;
  private final IncidentService incidentService;
  private final IncidentRepository incidents;
  private final AppUserRepository users;
  private final JdbcClient jdbc;
  private final MembershipService memberships;
  private final PasswordEncoder passwordEncoder;
  private final IncydentariuszProperties properties;
  private final LegalProperties legal;
  private final Clock clock;
  private final RemediationService remediation;
  private final DiagnosisService diagnosis;
  private final DependencyService dependencies;
  private final TaskService tasks;
  private final IncidentVulnerabilityRepository vulnerabilityLinks;

  DemoDataInitializer(
      OrganizationService organizations,
      IncidentService incidentService,
      IncidentRepository incidents,
      AppUserRepository users,
      JdbcClient jdbc,
      MembershipService memberships,
      PasswordEncoder passwordEncoder,
      IncydentariuszProperties properties,
      LegalProperties legal,
      Clock clock,
      RemediationService remediation,
      IncidentVulnerabilityRepository vulnerabilityLinks,
      DiagnosisService diagnosis,
      DependencyService dependencies,
      TaskService tasks) {
    this.tasks = tasks;
    this.dependencies = dependencies;
    this.diagnosis = diagnosis;
    this.remediation = remediation;
    this.vulnerabilityLinks = vulnerabilityLinks;
    this.organizations = organizations;
    this.incidentService = incidentService;
    this.incidents = incidents;
    this.users = users;
    this.jdbc = jdbc;
    this.memberships = memberships;
    this.passwordEncoder = passwordEncoder;
    this.properties = properties;
    this.legal = legal;
    this.clock = clock;
  }

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    boolean withoutDiagnosis =
        jdbc.sql("select count(*) from timeline_entry").query(Long.class).single() == 0;
    boolean withoutDependencies =
        jdbc.sql("select count(*) from project_dependency").query(Long.class).single() == 0;
    boolean withoutTasks =
        jdbc.sql("select count(*) from team_task").query(Long.class).single() == 0;
    boolean withoutLinks = vulnerabilityLinks.count() == 0;
    if (incidents.count() == 0) {
      AppUser owner = users.findByServiceOwnerTrue().orElse(null);
      organizationsAndGroups(owner);
      catalog();
      incidentsOfAcme(owner);
      incidentsOfOthers(owner);
      log.info("Założono dane demonstracyjne (incydentariusz.demo-data=true).");
    }
    team();
    if (withoutLinks && incidents.findByPublicId(id("ACME", "WEB", 42).format()).isPresent()) {
      catalog();
      vulnerabilities();
      log.info("Założono demonstracyjne wpisy CVE/CWE i raporty naprawcze.");
    }
    if (withoutDiagnosis && incidents.findByPublicId(id("ACME", "WEB", 42).format()).isPresent()) {
      diagnosis(id("ACME", "WEB", 42));
    }
    if (withoutDependencies
        && incidents.findByPublicId(id("ACME", "WEB", 42).format()).isPresent()) {
      dependencies();
    }
    if (withoutTasks && incidents.findByPublicId(id("ACME", "WEB", 42).format()).isPresent()) {
      tasks();
    }
  }

  /** Zadania zespołu ACME; kroki zmieniające status pokazują akcje. */
  private void tasks() {
    Set<Long> analyst =
        users.findByEmail("analityk@incydentariusz.local").stream()
            .map(AppUser::getId)
            .collect(Collectors.toSet());
    Organization acme = organizations.get("acme");
    tasks.create(
        acme,
        new TaskDetails(
            "Analiza",
            MemberRole.ANALYST,
            null,
            List.of(
                new TaskDetails.Step(null, "Zabezpiecz logi i dowody", null),
                new TaskDetails.Step(
                    null, "Wskaż słabość CWE i zacznij analizę", TaskAction.INVESTIGATE),
                new TaskDetails.Step(null, "Potwierdź ograniczenie skutków", TaskAction.MITIGATE)),
            analyst));
    tasks.create(
        acme,
        new TaskDetails(
            "Zamknięcie incydentu",
            MemberRole.ANALYST,
            TaskAction.RESOLVE,
            List.of(
                new TaskDetails.Step(null, "Opublikuj raport naprawczy", TaskAction.PUBLISH_REPORT),
                new TaskDetails.Step(null, "Powiadom zespół o wnioskach", null)),
            analyst));
  }

  /** Zależności sklepu ACME; jedna ma to samo CVE co incydent. */
  private void dependencies() {
    Project shop = organizations.getProject("acme", "shop");
    long log4j =
        dependencies
            .add(
                shop,
                new DependencyDetails(
                    DependencyEcosystem.MAVEN,
                    "org.apache.logging.log4j:log4j-core",
                    "2.14.1",
                    "pkg:maven/org.apache.logging.log4j/log4j-core@2.14.1"))
            .getId();
    dependencies.link(shop, log4j, "CVE-2021-44228", RemediationStatus.CONFIRMED, null, null);
    dependencies.add(
        shop, new DependencyDetails(DependencyEcosystem.NPM, "lodash", "4.17.21", null));
    dependencies.add(
        shop, new DependencyDetails(DependencyEcosystem.CONTAINER, "postgres", "17-alpine", null));
  }

  /** Oś czasu, IoC i źródła incydentu ACME; adresy z puli zarezerwowanej dla dokumentacji. */
  private void diagnosis(IncidentId id) {
    AppUser analyst = users.findByEmail("analityk@incydentariusz.local").orElse(null);
    diagnosis.addEntry(
        id,
        TimelineEntryType.DETECTION,
        at(2026, 11, 28, 9, 14),
        "Monitoring zgłosił połączenia wychodzące z serwera sklepu.",
        analyst);
    diagnosis.addEntry(
        id,
        TimelineEntryType.CONTAINMENT,
        at(2026, 11, 28, 9, 40),
        "Odcięto dotknięte hosty i zabezpieczono **obrazy dysków**.",
        analyst);
    diagnosis.addEntry(
        id,
        TimelineEntryType.ERADICATION,
        at(2026, 11, 28, 15, 30),
        "Wdrożono obrazy z biblioteką w wersji `2.17.1`.",
        analyst);
    diagnosis.addIoc(id, IocType.IP, "203.0.113.45", "Serwer LDAP atakującego");
    diagnosis.addIoc(id, IocType.URL, "ldap://203.0.113.45:1389/Exploit", null);
    diagnosis.addIoc(id, IocType.DOMAIN, "aktualizacje.example", "Domena z ładunkiem");
    // Ten sam adres w drugim incydencie pokazuje powiązane incydenty i szukanie po IoC.
    IncidentId vpn = id("ACME", "WEB", 41);
    if (incidents.findByPublicId(vpn.format()).isPresent()) {
      diagnosis.addIoc(vpn, IocType.IP, "203.0.113.45", null);
    }
    diagnosis.addReference(
        id, "Komunikat Apache o Log4j", "https://logging.apache.org/log4j/2.x/security.html");
  }

  /** Konta zespołów organizacji (z hasłem {@link #DEMO_PASSWORD}) do sprawdzania uprawnień. */
  private void team() {
    member("analityk@incydentariusz.local", "Anna Analityk", "acme", MemberRole.ANALYST);
    member("zglaszajacy@incydentariusz.local", "Zenon Zgłaszający", "or1", MemberRole.REPORTER);
    member("zarzadca@incydentariusz.local", "Maria Zarządca", "medx", MemberRole.MANAGER);
  }

  private void member(String email, String name, String org, MemberRole role) {
    if (users.findByEmail(email).isPresent()) {
      return;
    }
    AppUser user = new AppUser(email, name, Role.READER, clock.instant());
    user.changePasswordHash(passwordEncoder.encode(DEMO_PASSWORD));
    user.verifyEmail(clock.instant());
    user.acceptTerms(legal.termsVersion(), clock.instant());
    users.save(user);
    memberships.add(org, email, role);
  }

  private void organizationsAndGroups(AppUser owner) {
    organizations.describe(
        "acme",
        "ACME",
        "https://acme.example",
        "Slug zastrzeżony dla właściciela serwisu. Organizacja demonstracyjna.");
    organizations.describe(
        "kdr",
        "KDR",
        "https://kdr.example",
        "Organizacja właściciela serwisu, operator informatorów INF-0001–INF-0010.");
    organization(
        "fbr",
        "Fundacja Bezpieczny Region",
        "https://fbr.example",
        "Operator informatora INF-0193 obsługującego lokalne organizacje.",
        true,
        owner);
    organization(
        "or1",
        "Stowarzyszenie OR1",
        "https://or1.example",
        "Organizacja prowadząca incydenty u informatora INF-0193.",
        false,
        owner);
    organization(
        "medx",
        "Szpital Miejski MEDX",
        "https://medx.example",
        "Placówka medyczna; incydenty przekazywane przez INF-0193.",
        true,
        owner);

    organizations.createGroup("acme", "web", "Aplikacje webowe", "Sklep i portal klienta.");
    organizations.createGroup("acme", "infra", "Infrastruktura", "Serwery, sieć, VPN.");
    organizations.createGroup("acme", "old", "Archiwum 2024", "Grupa zarchiwizowana.");
    organizations.archiveGroup("acme", "old");
    organizations.createInformantGroup("kdr");
    organizations.createGroup("kdr", "sec", "Bezpieczeństwo", "Incydenty własne KDR.");
    organizations.createInformantGroup("fbr");
    organizations.createGroup("or1", "ops", "Operacje", "Systemy wewnętrzne.");
    organizations.createGroup("medx", "his", "System szpitalny", "Rejestracja i dokumentacja.");

    organizations.createProject(
        "acme", "shop", "Sklep internetowy", "https://git.example/acme/shop");
    organizations.createProject("acme", "api", "API partnerów", "https://git.example/acme/api");
    organizations.createProject(
        "kdr", "incydentariusz", "Incydentariusz", "https://github.com/koder95/incydentariusz");
    organizations.createProject("or1", "portal", "Portal członkowski", null);
    organizations.createProject("medx", "rejestracja", "E-rejestracja", null);
  }

  private void organization(
      String slug,
      String name,
      String website,
      String description,
      boolean verified,
      AppUser owner) {
    organizations.create(slug, name, owner);
    organizations.describe(slug, name, website, description);
    organizations.markVerified(slug, verified);
  }

  private void incidentsOfAcme(AppUser owner) {
    incident(
        "acme",
        "web",
        42,
        new IncidentDetails(
            "Zdalne wykonanie kodu w sklepie przez podatną bibliotekę logowania",
            "Atakujący wykorzystał lookup JNDI w nagłówku User-Agent, uzyskując powłokę na"
                + " serwerze aplikacji sklepu.",
            """
            Atakujący wykorzystał lookup JNDI w nagłówku `User-Agent`, uzyskując powłokę na \
            serwerze aplikacji sklepu.

            ### Przebieg

            - Wykrycie przez system monitoringu i zgłoszenie zespołu dyżurnego.
            - Izolacja dotkniętych hostów i zabezpieczenie dowodów.
            - Analiza logów aplikacji i ruchu sieciowego.
            """,
            "Niedostępność usługi przez 3 godziny, możliwy odczyt danych konfiguracyjnych.",
            "Nieaktualna zależność w obrazie aplikacji; brak automatycznego skanowania SCA.",
            "Włączyć skanowanie zależności w CI, wprowadzić politykę aktualizacji w 72 h dla"
                + " krytycznych CVE.",
            Severity.CRITICAL,
            "shop",
            at(2026, 11, 28, 9, 14),
            at(2026, 11, 28, 8, 51),
            Set.of("rce", "supply")),
        IncidentStatus.MITIGATED,
        "CWE-502",
        owner);
    incident(
        "acme",
        "web",
        41,
        details(
            "Wyciek sesji z bramy VPN po przepełnieniu bufora",
            "Odczyt pamięci urządzenia brzegowego ujawnił tokeny sesji administratorów.",
            Severity.HIGH,
            null,
            at(2026, 11, 14, 22, 3),
            Set.of("session")),
        IncidentStatus.RESOLVED,
        "CWE-119",
        owner);
    incident(
        "acme",
        "infra",
        5,
        details(
            "Skan portów z sieci partnera",
            "Zautomatyzowany skan wykryty przez IDS; brak skutków.",
            Severity.LOW,
            null,
            at(2026, 8, 5, 3, 12),
            Set.of("recon")),
        IncidentStatus.RESOLVED,
        "CWE-200",
        owner);
    incident(
        "acme",
        "web",
        43,
        details(
            "Podejrzane logowania do panelu administracyjnego sklepu",
            "Seria udanych logowań z nowych adresów IP poza godzinami pracy; trwa weryfikacja.",
            Severity.MEDIUM,
            "shop",
            at(2026, 12, 6, 23, 40),
            Set.of("cred-leak")),
        IncidentStatus.DRAFT,
        null,
        owner);
  }

  private void incidentsOfOthers(AppUser owner) {
    incident(
        "kdr",
        "sec",
        7,
        details(
            "Podejrzana zmiana w zależności narzędzi kompresji w obrazie CI",
            "Weryfikacja sum kontrolnych wykazała zmodyfikowany pakiet w obrazie budującym.",
            Severity.HIGH,
            "incydentariusz",
            at(2026, 12, 1, 8, 30),
            Set.of("supply")),
        IncidentStatus.INVESTIGATING,
        "CWE-506",
        owner);
    incident(
        "kdr",
        "inf",
        1,
        details(
            "Rotacja tokenu informatora INF-0004 po wycieku w logach",
            "Token dostępowy informatora trafił do publicznego logu CI; unieważniono go po 12"
                + " minutach.",
            Severity.MEDIUM,
            null,
            at(2026, 10, 22, 13, 47),
            Set.of("cred-leak"),
            Set.of(LeakedData.KEYS),
            null),
        IncidentStatus.RESOLVED,
        "CWE-532",
        owner);
    incident(
        "or1",
        "ops",
        3,
        details(
            "Phishing z podszyciem pod zarząd stowarzyszenia",
            "Kampania e-mail z linkiem do fałszywego panelu logowania; 2 osoby podały hasła.",
            Severity.MEDIUM,
            "portal",
            at(2026, 12, 3, 10, 21),
            Set.of("phishing", "cred-leak"),
            Set.of(LeakedData.CREDENTIALS, LeakedData.CONTACT),
            "2 konta członkowskie"),
        IncidentStatus.PUBLISHED,
        null,
        owner);
    incident(
        "medx",
        "his",
        12,
        details(
            "Wstrzyknięcie SQL w wyszukiwarce e-rejestracji",
            "Parametr wyszukiwania lekarza pozwalał na odczyt tabel słownikowych.",
            Severity.HIGH,
            "rejestracja",
            at(2026, 9, 18, 7, 55),
            Set.of("injection")),
        IncidentStatus.RESOLVED,
        "CWE-89",
        owner);
    incident(
        "fbr",
        "inf",
        2,
        details(
            "Przerwa w synchronizacji INF-0193 z centralą",
            "Wygaśnięcie certyfikatu TLS zatrzymało wysyłkę na 6 godzin; kolejka nadrobiona.",
            Severity.INFORMATIONAL,
            null,
            at(2026, 11, 11, 0, 0),
            Set.of("avail")),
        IncidentStatus.RESOLVED,
        "CWE-703",
        owner);
  }

  /** Tworzy incydent o zadanym numerze (ustawiając licznik grupy) i doprowadza go do statusu. */
  private void incident(
      String org,
      String group,
      int number,
      IncidentDetails details,
      IncidentStatus status,
      String weakness,
      AppUser owner) {
    IncidentGroup incidentGroup = organizations.getGroup(org, group);
    jdbc.sql(
            """
            insert into incident_counter (organization_id, group_id, year, last_value)
            values (:organization, :group, :year, :value)
            on conflict (organization_id, group_id, year) do update set last_value = :value
            """)
        .param("organization", incidentGroup.getOrganization().getId())
        .param("group", incidentGroup.getId())
        .param("year", Year.now(clock).getValue())
        .param("value", number - 1)
        .update();
    IncidentId id = incidentService.create(org, group, details, owner).getIncidentId();
    if (weakness != null) {
      link(id, weakness, null);
    }
    for (IncidentStatus step : path(status)) {
      incidentService.changeStatus(id, step);
    }
  }

  /**
   * Katalogi CVE/CWE (gdy import z MITRE jeszcze nie zadziałał). Wpisy katalogu nie nadpisują
   * danych z prawdziwego importu ani z NVD.
   */
  private void catalog() {
    cwe("CWE-20", "Improper Input Validation", null);
    cwe(
        "CWE-74",
        "Improper Neutralization of Special Elements in Output Used by a Downstream"
            + " Component ('Injection')",
        "CWE-707");
    cwe(
        "CWE-79",
        "Improper Neutralization of Input During Web Page Generation ('Cross-site" + " Scripting')",
        "CWE-74");
    cwe(
        "CWE-89",
        "Improper Neutralization of Special Elements used in an SQL Command ('SQL" + " Injection')",
        "CWE-943");
    cwe(
        "CWE-119",
        "Improper Restriction of Operations within the Bounds of a Memory Buffer",
        "CWE-118");
    cwe("CWE-200", "Exposure of Sensitive Information to an Unauthorized Actor", "CWE-668");
    cwe("CWE-532", "Insertion of Sensitive Information into Log File", "CWE-538");
    cwe("CWE-703", "Improper Check or Handling of Exceptional Conditions", null);
    cwe("CWE-287", "Improper Authentication", "CWE-284");
    cwe("CWE-502", "Deserialization of Untrusted Data", "CWE-913");
    cwe("CWE-506", "Embedded Malicious Code", "CWE-912");
    cwe("CWE-798", "Use of Hard-coded Credentials", "CWE-1391");
    cwe(
        "CWE-917",
        "Improper Neutralization of Special Elements used in an Expression Language"
            + " Statement ('Expression Language Injection')",
        "CWE-77");
    cve(
        "CVE-2021-44228",
        "Apache Log4j2 Remote Code Execution Vulnerability",
        "Apache Log4j2 JNDI features used in configuration, log messages, and parameters do not"
            + " protect against attacker controlled LDAP and other JNDI related endpoints.",
        "10.0",
        "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:C/C:H/I:H/A:H",
        at(2021, 12, 10, 11, 15),
        "CWE-20",
        "CWE-502",
        "CWE-917");
    cve(
        "CVE-2023-4966",
        "Citrix Bleed: NetScaler ADC and Gateway Buffer Overflow",
        "Sensitive information disclosure in NetScaler ADC and NetScaler Gateway when configured as"
            + " a Gateway or AAA virtual server.",
        "7.5",
        "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:N/A:N",
        at(2023, 10, 10, 16, 15),
        "CWE-119");
    cve(
        "CVE-2024-3094",
        "Malicious code in xz upstream tarballs",
        "Malicious code was discovered in the upstream tarballs of xz, starting with version"
            + " 5.6.0.",
        "10.0",
        "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:C/C:H/I:H/A:H",
        at(2024, 3, 29, 17, 15),
        "CWE-506");
  }

  /** Stany naprawy i raporty incydentów ACME i KDR. */
  private void vulnerabilities() {
    IncidentId log4shell = id("ACME", "WEB", 42);
    long cve = link(log4shell, "CVE-2021-44228", "shop");
    remediation.change(
        log4shell,
        cve,
        RemediationStatus.REMEDIATED,
        "2.17.1",
        "Zaktualizowano zależność i przebudowano obrazy.",
        "shop",
        null);
    long deserialization = link(log4shell, "CWE-502", "shop");
    remediation.change(
        log4shell,
        deserialization,
        RemediationStatus.REMEDIATED,
        null,
        "Wyłączono lookupy JNDI w konfiguracji logowania.",
        "shop",
        null);
    long expression = link(log4shell, "CWE-917", null);
    remediation.change(
        log4shell,
        expression,
        RemediationStatus.RISK_ACCEPTED,
        null,
        "Szablony wiadomości e-mail nadal używają wyrażeń; tylko dane z zaufanego źródła.",
        null,
        null);
    remediation.saveSummary(
        log4shell,
        "Podatna biblioteka logowania została zaktualizowana we wszystkich obrazach sklepu."
            + " Lookupy JNDI wyłączono także w konfiguracji.");
    remediation.publish(log4shell, null);

    IncidentId vpn = id("ACME", "WEB", 41);
    long bleed = link(vpn, "CVE-2023-4966", null);
    remediation.change(
        vpn,
        bleed,
        RemediationStatus.REMEDIATED,
        "14.1-8.50",
        "Zaktualizowano bramę i unieważniono wszystkie sesje.",
        null,
        null);
    remediation.change(
        vpn,
        link(vpn, "CWE-119", null),
        RemediationStatus.REMEDIATED,
        "14.1-8.50",
        null,
        null,
        null);
    remediation.saveSummary(
        vpn, "Brama VPN działa na poprawionym oprogramowaniu; wszystkie sesje unieważniono.");
    remediation.publish(vpn, null);

    IncidentId xz = id("KDR", "SEC", 7);
    long backdoor = link(xz, "CVE-2024-3094", "incydentariusz");
    remediation.change(
        xz, backdoor, RemediationStatus.CONFIRMED, null, null, "incydentariusz", null);
    link(xz, "CWE-506", null);
  }

  private long link(IncidentId incident, String reference, String project) {
    // Słabość podpięta przy tworzeniu incydentu zostaje ta sama.
    for (IncidentVulnerability existing : remediation.entries(incidentService.get(incident))) {
      if (existing.getRefId().equals(reference)) {
        return existing.getId();
      }
    }
    return remediation
        .link(incident, reference, RemediationStatus.CONFIRMED, project, null, null)
        .getId();
  }

  private IncidentId id(String org, String group, int number) {
    return IncidentId.parse(
        "INC-%s-%s-%d-%04d".formatted(org, group, Year.now(clock).getValue(), number));
  }

  private void cwe(String id, String name, String parent) {
    jdbc.sql(
            """
            insert into cwe_entry (cwe_id, name, parent_id, imported_at)
            values (:id, :name, :parent, :now) on conflict (cwe_id) do nothing
            """)
        .param("id", id)
        .param("name", name)
        .param("parent", parent)
        .param("now", java.sql.Timestamp.from(clock.instant().minus(java.time.Duration.ofDays(60))))
        .update();
  }

  private void cve(
      String id,
      String title,
      String description,
      String cvss,
      String vector,
      Instant published,
      String... cwes) {
    int inserted =
        jdbc.sql(
                """
                insert into cve_entry (cve_id, title, description, cvss_score, cvss_vector,
                  published_at, source, synced_at, created_at)
                values (:id, :title, :description, :cvss, :vector, :published, 'NVD', :now, :now)
                on conflict (cve_id) do nothing
                """)
            .param("id", id)
            .param("title", title)
            .param("description", description)
            .param("cvss", new java.math.BigDecimal(cvss))
            .param("vector", vector)
            .param("published", java.sql.Timestamp.from(published))
            .param("now", java.sql.Timestamp.from(clock.instant()))
            .update();
    if (inserted > 0) {
      for (String cwe : cwes) {
        jdbc.sql("insert into cve_cwe (cve_id, cwe_id) values (:cve, :cwe)")
            .param("cve", id)
            .param("cwe", cwe)
            .update();
      }
    }
  }

  private static List<IncidentStatus> path(IncidentStatus target) {
    return switch (target) {
      case DRAFT -> List.of();
      case PUBLISHED -> List.of(IncidentStatus.PUBLISHED);
      case REJECTED -> List.of(IncidentStatus.PUBLISHED, IncidentStatus.REJECTED);
      default -> List.of(IncidentStatus.PUBLISHED, target);
    };
  }

  private static IncidentDetails details(
      String title,
      String summary,
      Severity severity,
      String project,
      Instant detectedAt,
      Set<String> categories) {
    return new IncidentDetails(
        title, summary, summary, severity, project, detectedAt, null, categories);
  }

  private static IncidentDetails details(
      String title,
      String summary,
      Severity severity,
      String project,
      Instant detectedAt,
      Set<String> categories,
      Set<LeakedData> leakedData,
      String leakedDataNote) {
    return new IncidentDetails(
        title,
        summary,
        summary,
        null,
        null,
        null,
        severity,
        project,
        detectedAt,
        null,
        categories,
        Set.of(),
        leakedData,
        leakedDataNote);
  }

  private Instant at(int year, int month, int day, int hour, int minute) {
    return LocalDateTime.of(year, month, day, hour, minute)
        .atZone(properties.timeZone())
        .toInstant();
  }
}
