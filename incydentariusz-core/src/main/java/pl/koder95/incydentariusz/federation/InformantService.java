package pl.koder95.incydentariusz.federation;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.access.AccessPolicy;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.common.WebAddresses;
import pl.koder95.incydentariusz.organization.IncidentGroup;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.organization.OrganizationService;

/**
 * Rejestr informatorów centrali (R-FED-2, R-FED-3). Istnieje tylko w trybie {@code CENTRAL}: u
 * informatora jest pusty, a zmiany zgłaszają brak zasobu. Każde wywołanie z sieci musi poprzedzać
 * {@link AccessPolicy#canManageInformants}.
 */
@Service
@Transactional
public class InformantService {

  /** Początek każdego tokenu; ułatwia znalezienie go w dziennikach i repozytoriach. */
  static final String TOKEN_PREFIX = "inf_";

  private static final int NAME_LENGTH = 200;
  private static final Pattern CODE = Pattern.compile("(?i)INF-(\\d{4})");
  private static final SecureRandom RANDOM = new SecureRandom();

  private final InformantRepository informants;
  private final OrganizationService organizations;
  private final AssignedOrganizations assigned;
  private final IncydentariuszProperties properties;
  private final JdbcClient jdbc;
  private final Clock clock;

  InformantService(
      InformantRepository informants,
      OrganizationService organizations,
      AssignedOrganizations assigned,
      IncydentariuszProperties properties,
      JdbcClient jdbc,
      Clock clock) {
    this.informants = informants;
    this.organizations = organizations;
    this.assigned = assigned;
    this.properties = properties;
    this.jdbc = jdbc;
    this.clock = clock;
  }

  /**
   * Informator z nowym tokenem.
   *
   * @param token jawny token; w bazie jest tylko jego skrót, więc nie da się go pokazać ponownie
   */
  public record Issued(Informant informant, String token) {
    @Override
    public String toString() {
      return "Issued[" + informant.getCode() + "]";
    }
  }

  /** Czy ta instancja prowadzi rejestr informatorów. */
  public boolean isAvailable() {
    return properties.isCentral();
  }

  /** Wszyscy informatorzy w kolejności numerów. */
  @Transactional(readOnly = true)
  public List<Informant> list() {
    return isAvailable() ? informants.findAllByOrderByNumberAsc() : List.of();
  }

  /** Informatorzy prowadzeni przez organizację. */
  @Transactional(readOnly = true)
  public List<Informant> operatedBy(Organization operator) {
    return isAvailable()
        ? informants.findByOperatorIdOrderByNumberAsc(operator.getId())
        : List.of();
  }

  /**
   * Zwraca informatora.
   *
   * @param code numer {@code INF-NNNN}, wielkość liter bez znaczenia
   * @throws ResourceNotFoundException gdy nie ma takiego numeru
   */
  @Transactional(readOnly = true)
  public Informant get(String code) {
    requireAvailable();
    Matcher matcher = CODE.matcher(code == null ? "" : code);
    return (matcher.matches()
            ? informants.findByNumber(Integer.parseInt(matcher.group(1)))
            : Optional.<Informant>empty())
        .orElseThrow(() -> new ResourceNotFoundException("Nie ma informatora " + code + "."));
  }

  /** Czy organizacja ma grupę {@code INF}, której wymaga rejestracja. */
  @Transactional(readOnly = true)
  public boolean hasGroup(Organization operator) {
    return organizations.groups(operator.getSlug()).stream()
        .anyMatch(g -> IncidentGroup.INFORMANT_GROUP_SLUG.equals(g.getSlug()) && !g.isArchived());
  }

  /** Wolne numery z zarezerwowanej puli; puste, gdy operator nie ma do niej prawa. */
  @Transactional(readOnly = true)
  public List<Integer> freeReservedNumbers(Organization operator) {
    if (!isReservedOperator(operator)) {
      return List.of();
    }
    List<Integer> taken =
        jdbc.sql("select number from informant where number <= :last")
            .param("last", Informant.LAST_RESERVED_NUMBER)
            .query(Integer.class)
            .list();
    return IntStream.rangeClosed(1, Informant.LAST_RESERVED_NUMBER)
        .boxed()
        .filter(n -> !taken.contains(n))
        .toList();
  }

  /**
   * Rejestruje informatora w stanie {@link InformantStatus#PENDING} i wydaje mu token.
   *
   * @param operator organizacja prowadząca instancję; musi mieć grupę {@code INF}
   * @param reservedNumber numer z puli KDR albo {@code null}: kolejny od {@code INF-0011}
   * @throws RuleViolationException gdy brakuje grupy, numer jest niedostępny albo dane niepoprawne
   */
  public Issued register(
      Organization operator, String name, String baseUrl, Integer reservedNumber) {
    requireAvailable();
    if (!hasGroup(operator)) {
      throw new RuleViolationException(
          "Organizacja %s nie ma grupy INF. Utwórz ją przed rejestracją informatora."
              .formatted(operator.getCode()));
    }
    // Numery nadaje jedna transakcja naraz: bez luk i bez dwóch takich samych.
    jdbc.sql("lock table informant in share row exclusive mode").update();
    int number = reservedNumber == null ? nextNumber() : reserved(operator, reservedNumber);
    Informant informant = new Informant(number, operator, clock.instant());
    describe(informant, name, baseUrl);
    String token = issueToken(informant);
    return new Issued(informants.save(informant), token);
  }

  /** Zmienia nazwę i adres instancji. */
  public Informant describe(String code, String name, String baseUrl) {
    Informant informant = get(code);
    describe(informant, name, baseUrl);
    return informant;
  }

  /** Aktywuje informatora, także zawieszonego. */
  public Informant activate(String code) {
    Informant informant = get(code);
    informant.changeStatus(InformantStatus.ACTIVE);
    return informant;
  }

  /** Zawiesza informatora: token zostaje, ale centrala go nie przyjmuje. */
  public Informant suspend(String code) {
    Informant informant = get(code);
    informant.changeStatus(InformantStatus.SUSPENDED);
    return informant;
  }

  /** Wydaje nowy token; poprzedni od razu przestaje działać. */
  public Issued rotateToken(String code) {
    Informant informant = get(code);
    return new Issued(informant, issueToken(informant));
  }

  /** Unieważnia token bez wydawania nowego. */
  public Informant revokeToken(String code) {
    Informant informant = get(code);
    informant.revokeToken();
    return informant;
  }

  /**
   * Przypisuje organizację do informatora: od tej chwili to on nadaje numery jej incydentom.
   *
   * @throws RuleViolationException gdy organizację prowadzi już informator albo ma ona incydenty w
   *     centrali; ich numery mogłyby się wtedy powtórzyć
   */
  public Organization assign(String code, String organizationSlug) {
    Informant informant = get(code);
    Organization organization = organizations.get(organizationSlug);
    // Zgłaszanie incydentu trzyma tę samą blokadę (AssignedOrganizations.requireLocal).
    jdbc.sql("select id from organization where id = :id for update")
        .param("id", organization.getId())
        .query(Long.class)
        .single();
    assigned
        .informantOf(organization)
        .ifPresent(other -> {
          throw new RuleViolationException(
              "Organizację %s prowadzi już %s.".formatted(organization.getCode(), other));
        });
    boolean ownIncidents =
        jdbc.sql(
                """
                select exists (select 1 from incident i
                  left join received_incident r
                    on r.incident_id = i.id and r.informant_id = :informant
                  where i.owner_organization_id = :organization and r.incident_id is null)
                """)
            .param("informant", informant.getId())
            .param("organization", organization.getId())
            .query(Boolean.class)
            .single();
    // Wcześniej odebrane od tego samego informatora nie przeszkadzają: to jego numery.
    if (ownIncidents) {
      throw new RuleViolationException(
          ("Organizacja %s ma już incydenty w centrali. Numery nadawane przez informatora mogłyby"
                  + " się z nimi powtórzyć.")
              .formatted(organization.getCode()));
    }
    informant.assign(organization);
    return organization;
  }

  /**
   * Zdejmuje przypisanie organizacji; numery jej nowych incydentów znów nadaje centrala. Odebrane
   * wcześniej zostają tylko do odczytu.
   */
  public Organization unassign(String code, String organizationSlug) {
    Informant informant = get(code);
    Organization organization = organizations.get(organizationSlug);
    jdbc.sql("select id from organization where id = :id for update")
        .param("id", organization.getId())
        .query(Long.class)
        .single();
    if (!informant.unassign(organization)) {
      throw new ResourceNotFoundException(
          "%s nie prowadzi organizacji %s.".formatted(informant.getCode(), organization.getCode()));
    }
    // Pobranych żądań to nie dotyczy: informator mógł już utworzyć z nich szkice.
    jdbc.sql(
            """
            update incident_request set state = 'REFUSED', decided_at = :now, note = :note
            where organization_id = :id and state = 'WAITING' and fetched_at is null
            """)
        .param("now", Timestamp.from(clock.instant()))
        .param("note", "Incydenty tej organizacji prowadzi znów ta instancja. Wyślij ponownie.")
        .param("id", organization.getId())
        .update();
    return organization;
  }

  /**
   * Rozpoznaje informatora po tokenie. Przyczyna odmowy nie jest podawana: nieznany, wycofany i
   * unieważniony token oraz informator nieaktywny wyglądają tak samo.
   */
  @Transactional(readOnly = true)
  public Optional<Informant> authenticate(String token) {
    if (!isAvailable()
        || token == null
        || !token.startsWith(TOKEN_PREFIX)
        || token.length() > 100) {
      return Optional.empty();
    }
    return informants
        .findByTokenHash(hash(token))
        .filter(i -> i.getStatus() == InformantStatus.ACTIVE);
  }

  private void requireAvailable() {
    if (!isAvailable()) {
      throw new ResourceNotFoundException("Rejestr informatorów prowadzi centrala.");
    }
  }

  private static boolean isReservedOperator(Organization operator) {
    return Informant.RESERVED_OPERATOR.equals(operator.getSlug());
  }

  private int nextNumber() {
    int next =
        jdbc.sql("select coalesce(max(number), 0) + 1 from informant where number > :last")
            .param("last", Informant.LAST_RESERVED_NUMBER)
            .query(Integer.class)
            .single();
    next = Math.max(next, Informant.LAST_RESERVED_NUMBER + 1);
    if (next > Informant.LAST_NUMBER) {
      throw new RuleViolationException("Skończyły się numery informatorów.");
    }
    return next;
  }

  private int reserved(Organization operator, int number) {
    if (!isReservedOperator(operator)) {
      throw new RuleViolationException(
          "Numery INF-0001–INF-0010 są zarezerwowane dla informatorów organizacji KDR.");
    }
    if (!freeReservedNumbers(operator).contains(number)) {
      throw new RuleViolationException("Numer z puli KDR jest zajęty albo spoza zakresu.");
    }
    return number;
  }

  private static void describe(Informant informant, String name, String baseUrl) {
    String stripped = name == null ? "" : name.strip();
    if (stripped.isEmpty() || stripped.length() > NAME_LENGTH) {
      throw new RuleViolationException(
          "Podaj nazwę informatora, najwyżej " + NAME_LENGTH + " znaków.");
    }
    informant.describe(stripped, WebAddresses.instance(baseUrl));
  }

  private String issueToken(Informant informant) {
    byte[] bytes = new byte[32];
    RANDOM.nextBytes(bytes);
    String token = TOKEN_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    informant.issueToken(hash(token), clock.instant());
    return token;
  }

  static String hash(String token) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
