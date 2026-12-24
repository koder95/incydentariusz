package pl.koder95.incydentariusz.moderation;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.organization.OrganizationRepository;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.RegistrationService;

/** Zgłoszenia treści bezprawnych albo sprzecznych z regulaminem (R-LAW-6). */
@Service
@Transactional
public class ContentReportService {

  /** Najdłuższe uzasadnienie zgłoszenia. */
  public static final int MAX_EXPLANATION = 4000;

  private static final int MIN_EXPLANATION = 20;
  private static final int MAX_PATH = 500;
  private static final int MAX_NAME = 200;
  private static final int DECIDED_LIMIT = 50;

  private static final Pattern INCIDENT = Pattern.compile("^/incidents/([^/?#]+).*");
  private static final Pattern ORGANIZATION = Pattern.compile("^/(?:orgs|projects)/([^/?#]+).*");

  private final JdbcClient jdbc;
  private final OrganizationRepository organizations;
  private final ContentModeration moderation;
  private final ModerationMails mails;
  private final IncydentariuszProperties properties;
  private final Clock clock;

  ContentReportService(
      JdbcClient jdbc,
      OrganizationRepository organizations,
      ContentModeration moderation,
      ModerationMails mails,
      IncydentariuszProperties properties,
      Clock clock) {
    this.jdbc = jdbc;
    this.organizations = organizations;
    this.moderation = moderation;
    this.mails = mails;
    this.properties = properties;
    this.clock = clock;
  }

  /**
   * Treść formularza zgłoszenia.
   *
   * @param address adres strony w tym serwisie albo identyfikator incydentu
   * @param goodFaith oświadczenie, że zgłoszenie jest prawdziwe i złożone w dobrej wierze
   */
  public record Submission(
      String address,
      ReportReason reason,
      String explanation,
      String name,
      String email,
      boolean goodFaith) {}

  /**
   * Przyjmuje zgłoszenie. Wynik nie zdradza, czy pod adresem jest coś, czego nie widać publicznie.
   *
   * @param user zalogowane konto albo {@code null}
   * @return numer zgłoszenia
   */
  public long submit(Submission form, AppUser user) {
    String path = path(form.address());
    if (form.reason() == null) {
      throw new RuleViolationException("Wybierz powód zgłoszenia.");
    }
    String explanation = strip(form.explanation());
    if (explanation.length() < MIN_EXPLANATION || explanation.length() > MAX_EXPLANATION) {
      throw new RuleViolationException(
          "Uzasadnienie musi mieć od %d do %d znaków.".formatted(MIN_EXPLANATION, MAX_EXPLANATION));
    }
    String name = strip(form.name());
    String email = strip(form.email());
    if (!form.reason().allowsAnonymous() && (name.isEmpty() || email.isEmpty())) {
      throw new RuleViolationException("Podaj imię i nazwisko albo nazwę oraz adres e-mail.");
    }
    if (name.length() > MAX_NAME) {
      throw new RuleViolationException("Podpis może mieć najwyżej " + MAX_NAME + " znaków.");
    }
    if (!email.isEmpty()) {
      email = RegistrationService.checkEmail(email);
    }
    if (!form.goodFaith()) {
      throw new RuleViolationException("Potwierdź, że zgłoszenie jest prawdziwe.");
    }
    Matcher incident = INCIDENT.matcher(path);
    Optional<IncidentId> id =
        incident.matches() ? IncidentId.tryParse(incident.group(1)) : Optional.empty();
    Matcher organization = ORGANIZATION.matcher(path);
    long number =
        jdbc.sql(
                """
                insert into content_report (path, incident_id, organization_id, reason, explanation,
                  reporter_name, reporter_email, reporter_id, created_at)
                values (:path, (select id from incident where public_id = :incident),
                  coalesce((select owner_organization_id from incident where public_id = :incident),
                    (select id from organization where slug = :organization)),
                  :reason, :explanation, :name, :email, :user, :now)
                returning id
                """)
            .param("path", path)
            .param("incident", id.map(IncidentId::format).orElse(""))
            .param(
                "organization",
                organization.matches()
                    ? organization.group(1).toLowerCase(java.util.Locale.ROOT)
                    : "")
            .param("reason", form.reason().name())
            .param("explanation", explanation)
            .param("name", name.isEmpty() ? null : name, java.sql.Types.VARCHAR)
            .param("email", email.isEmpty() ? null : email, java.sql.Types.VARCHAR)
            .param("user", user == null ? null : user.getId(), java.sql.Types.BIGINT)
            .param("now", Timestamp.from(clock.instant()))
            .query(Long.class)
            .single();
    if (!email.isEmpty()) {
      mails.received(email, number);
    }
    return number;
  }

  /** Zgłoszenia czekające na decyzję, od najstarszego, a po nich ostatnio rozpatrzone. */
  @Transactional(readOnly = true)
  public List<ContentReport> list() {
    return jdbc.sql(
            SELECT
                + """
                where r.decided_at is null or r.id in (select id from content_report
                  where decided_at is not null order by decided_at desc limit :limit)
                order by r.decided_at desc nulls first, r.id
                """)
        .param("limit", DECIDED_LIMIT)
        .query(ContentReportService::read)
        .list();
  }

  @Transactional(readOnly = true)
  public int countOpen() {
    return jdbc.sql("select count(*) from content_report where decided_at is null")
        .query(Integer.class)
        .single();
  }

  /**
   * Rozstrzyga zgłoszenie i zawiadamia obie strony. Zespół nie dowiaduje się, kto zgłaszał.
   *
   * @throws RuleViolationException gdy zgłoszenie już rozpatrzono albo nie ma czego zablokować
   */
  public void decide(long number, ReportDecision decision, String text) {
    String justification = ContentModeration.justification(text);
    jdbc.sql("select id from content_report where id = :id for update")
        .param("id", number)
        .query(Long.class)
        .optional()
        .orElseThrow(() -> new ResourceNotFoundException("Nie ma takiego zgłoszenia."));
    ContentReport report =
        jdbc.sql(SELECT + " where r.id = :id")
            .param("id", number)
            .query(ContentReportService::read)
            .single();
    if (report.decision() != null) {
      throw new RuleViolationException("To zgłoszenie jest już rozpatrzone.");
    }
    if (decision == ReportDecision.BLOCKED) {
      if (report.incident() == null || !report.incidentPublic()) {
        throw new RuleViolationException("Zablokować można tylko publiczny incydent.");
      }
      moderation.block(IncidentId.parse(report.incident()), justification);
    } else if (decision == ReportDecision.ACTED && report.organization() != null) {
      organizations
          .findBySlug(report.organization())
          .ifPresent(o ->
              mails.team(o, report.path(), "Podjęliśmy działania opisane niżej.", justification));
    }
    jdbc.sql(
            """
            update content_report set decision = :decision, justification = :text, decided_at = :now
            where id = :id
            """)
        .param("decision", decision.name())
        .param("text", justification)
        .param("now", Timestamp.from(clock.instant()))
        .param("id", number)
        .update();
    if (report.reporterEmail() != null) {
      mails.decided(report.reporterEmail(), number, report.path(), decision, justification);
    }
  }

  private static final String SELECT =
      """
      select r.*, i.public_id, o.slug,
        coalesce(i.status <> 'DRAFT' and i.blocked_at is null, false) as is_public
      from content_report r left join incident i on i.id = r.incident_id
      left join organization o on o.id = r.organization_id
      """;

  private static ContentReport read(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
    String decision = rs.getString("decision");
    Timestamp decided = rs.getTimestamp("decided_at");
    return new ContentReport(
        rs.getLong("id"),
        rs.getString("path"),
        rs.getString("public_id"),
        rs.getBoolean("is_public"),
        rs.getString("slug"),
        ReportReason.valueOf(rs.getString("reason")),
        rs.getString("explanation"),
        rs.getString("reporter_name"),
        rs.getString("reporter_email"),
        rs.getTimestamp("created_at").toInstant(),
        decision == null ? null : ReportDecision.valueOf(decision),
        rs.getString("justification"),
        decided == null ? null : decided.toInstant());
  }

  /** Ścieżka w tym serwisie; obcy adres trafiłby potem do e-maila jako link. */
  private String path(String address) {
    String text = strip(address);
    Optional<IncidentId> id = IncidentId.tryParse(text);
    if (id.isPresent()) {
      return "/incidents/" + id.get().format();
    }
    if (text.startsWith(properties.baseUrl())) {
      text = text.substring(properties.baseUrl().length());
      text = text.isEmpty() ? "/" : text;
    }
    if (!text.matches("/(?!/)[^\\s\\\\<>\"]*") || text.length() > MAX_PATH) {
      throw new RuleViolationException(
          "Podaj adres strony w tym serwisie (%s/…) albo identyfikator incydentu."
              .formatted(properties.baseUrl()));
    }
    return text;
  }

  private static String strip(String text) {
    return text == null ? "" : text.strip();
  }
}
