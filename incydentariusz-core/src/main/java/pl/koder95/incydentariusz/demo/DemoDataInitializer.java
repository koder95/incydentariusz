package pl.koder95.incydentariusz.demo;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.Year;
import java.util.List;
import java.util.Set;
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
import pl.koder95.incydentariusz.incident.IncidentDetails;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.incident.IncidentRepository;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.organization.IncidentGroup;
import pl.koder95.incydentariusz.organization.MemberRole;
import pl.koder95.incydentariusz.organization.MembershipService;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;
import pl.koder95.incydentariusz.user.Role;

/**
 * Zakłada fikcyjne dane demonstracyjne przy pustej bazie, gdy {@code incydentariusz.demo-data} jest
 * włączone (profil {@code dev}). Identyfikatory incydentów są takie jak w makietach z Etapu 2, więc
 * odnośniki z niepodłączonych jeszcze widoków (CVE/CWE, powiadomienia) prowadzą do istniejących
 * incydentów.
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
  private final Clock clock;

  DemoDataInitializer(
      OrganizationService organizations,
      IncidentService incidentService,
      IncidentRepository incidents,
      AppUserRepository users,
      JdbcClient jdbc,
      MembershipService memberships,
      PasswordEncoder passwordEncoder,
      IncydentariuszProperties properties,
      Clock clock) {
    this.organizations = organizations;
    this.incidentService = incidentService;
    this.incidents = incidents;
    this.users = users;
    this.jdbc = jdbc;
    this.memberships = memberships;
    this.passwordEncoder = passwordEncoder;
    this.properties = properties;
    this.clock = clock;
  }

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    if (incidents.count() == 0) {
      AppUser owner = users.findByServiceOwnerTrue().orElse(null);
      organizationsAndGroups(owner);
      incidentsOfAcme(owner);
      incidentsOfOthers(owner);
      log.info("Założono dane demonstracyjne (incydentariusz.demo-data=true).");
    }
    team();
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
    organizations.createGroup("kdr", "inf", "Informatorzy", "Incydenty instancji informatorów.");
    organizations.createGroup("kdr", "sec", "Bezpieczeństwo", "Incydenty własne KDR.");
    organizations.createGroup("fbr", "inf", "Informatorzy", "Incydenty instancji INF-0193.");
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
            new BigDecimal("10.0"),
            "shop",
            at(2026, 11, 28, 9, 14),
            at(2026, 11, 28, 8, 51),
            Set.of("rce", "supply")),
        IncidentStatus.MITIGATED,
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
            Set.of("cred-leak")),
        IncidentStatus.RESOLVED,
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
            Set.of("phishing", "cred-leak")),
        IncidentStatus.PUBLISHED,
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
        owner);
  }

  /** Tworzy incydent o zadanym numerze (ustawiając licznik grupy) i doprowadza go do statusu. */
  private void incident(
      String org,
      String group,
      int number,
      IncidentDetails details,
      IncidentStatus status,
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
    for (IncidentStatus step : path(status)) {
      incidentService.changeStatus(id, step);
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
        title, summary, summary, severity, null, project, detectedAt, null, categories);
  }

  private Instant at(int year, int month, int day, int hour, int minute) {
    return LocalDateTime.of(year, month, day, hour, minute)
        .atZone(properties.timeZone())
        .toInstant();
  }
}
