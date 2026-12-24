package pl.koder95.incydentariusz.account;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.organization.MembershipRepository;
import pl.koder95.incydentariusz.organization.MembershipService;
import pl.koder95.incydentariusz.user.AccountMail;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;
import pl.koder95.incydentariusz.user.Role;

/** Kopia danych konta i jego usunięcie (R-LAW-4). */
@Service
@Transactional
public class AccountDataService {

  /** Tabele z danymi, które należą tylko do konta i znikają razem z nim. */
  private static final List<String> OWN_TABLES =
      List.of(
          "subscription",
          "notification",
          "team_task_assignee",
          "user_totp",
          "user_recovery_code",
          "email_verification",
          "password_reset",
          "email_change");

  private final AppUserRepository users;
  private final MembershipRepository memberships;
  private final MembershipService teams;
  private final JdbcClient jdbc;
  private final ApplicationEventPublisher events;
  private final IncydentariuszProperties properties;
  private final Clock clock;

  AccountDataService(
      AppUserRepository users,
      MembershipRepository memberships,
      MembershipService teams,
      JdbcClient jdbc,
      ApplicationEventPublisher events,
      IncydentariuszProperties properties,
      Clock clock) {
    this.users = users;
    this.memberships = memberships;
    this.teams = teams;
    this.jdbc = jdbc;
    this.events = events;
    this.properties = properties;
    this.clock = clock;
  }

  /**
   * Dane konta do pobrania. Bez haseł, sekretów i cudzych danych. Wpisy są wymienione bez treści,
   * bo ta należy do organizacji i może być zastrzeżona.
   */
  @Transactional(readOnly = true)
  public Map<String, Object> export(AppUser user) {
    long id = user.getId();
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("serwis", properties.baseUrl());
    data.put("pobrano", clock.instant().toString());
    data.put(
        "konto",
        rows(
                """
                select email, display_name as nazwa, role as rola, created_at as zalozono,
                  email_verified_at as potwierdzono_adres, notification_channel as kanal_powiadomien,
                  terms_version as wersja_regulaminu, terms_accepted_at as zaakceptowano_regulamin,
                  exists (select 1 from user_totp t where t.user_id = u.id) as weryfikacja_kodem
                from app_user u where id = :id
                """,
                id)
            .getFirst());
    data.put(
        "zespoly",
        rows(
            """
            select o.slug as organizacja, m.role as rola, m.created_at as od
            from organization_member m join organization o on o.id = m.organization_id
            where m.user_id = :id order by o.slug
            """,
            id));
    data.put(
        "zadania",
        rows(
            """
            select o.slug as organizacja, t.name as zadanie from team_task_assignee a
            join team_task t on t.id = a.task_id join organization o on o.id = t.organization_id
            where a.user_id = :id order by o.slug, t.name
            """,
            id));
    data.put(
        "subskrypcje",
        rows(
            """
            select target_type as rodzaj, coalesce(
                (select slug from organization where target_type = 'ORGANIZATION' and id = target_id),
                (select slug from project where target_type = 'PROJECT' and id = target_id),
                (select slug from incident_group
                  where target_type = 'INCIDENT_GROUP' and id = target_id),
                (select public_id from incident where target_type = 'INCIDENT' and id = target_id)
              ) as czego, min_severity as od_waznosci, channel as kanal, created_at as od
            from subscription where user_id = :id order by id
            """,
            id));
    data.put(
        "powiadomienia",
        rows(
            """
            select i.public_id as incydent, n.event_type as zdarzenie, n.created_at as kiedy,
              n.read_at as przeczytano
            from notification n join incident i on i.id = n.incident_id
            where n.user_id = :id order by n.id
            """,
            id));
    data.put(
        "zgloszenia_tresci",
        rows(
            """
            select path as czego, reason as powod, explanation as uzasadnienie,
              reporter_name as podpis, reporter_email as email, created_at as kiedy,
              decision as decyzja, justification as uzasadnienie_decyzji, decided_at as rozpatrzono
            from content_report where reporter_id = :id order by id
            """,
            id));
    data.put(
        "wpisy",
        rows(
            """
            select * from (
              select 'incydent' as rodzaj, public_id as gdzie, created_at as kiedy
                from incident where author_id = :id
              union all select 'os_czasu', i.public_id, t.created_at from timeline_entry t
                join incident i on i.id = t.incident_id where t.author_id = :id
              union all select 'zmiana', i.public_id, r.created_at from incident_revision r
                join incident i on i.id = r.incident_id where r.author_id = :id
              union all select 'zalacznik', i.public_id, a.created_at from attachment a
                join incident i on i.id = a.incident_id where a.author_id = :id
              union all select 'krok_zadania', i.public_id, c.checked_at from incident_task_check c
                join incident i on i.id = c.incident_id where c.checked_by = :id
              union all select 'raport_naprawczy', i.public_id, r.published_at
                from remediation_report r join incident i on i.id = r.incident_id
                where r.published_by = :id
              union all select 'zgloszenie_do_informatora', o.slug, q.created_at
                from incident_request q join organization o on o.id = q.organization_id
                where q.author_id = :id
            ) e order by kiedy
            """,
            id));
    return data;
  }

  /**
   * Usuwa konto: czyści dane osobowe, zostawia wpisy organizacji bez autora.
   *
   * @throws RuleViolationException gdy to konto administratora albo ostatniego zarządcy organizacji
   */
  public void delete(long userId) {
    AppUser user =
        users
            .findById(userId)
            .filter(u -> !u.isDeleted())
            .orElseThrow(() -> new ResourceNotFoundException("Nie ma takiego konta."));
    if (user.getRole() == Role.ADMIN) {
      // Konto powstaje z konfiguracji przy każdym starcie, więc i tak by wróciło.
      throw new RuleViolationException(
          "Konta administratora nie można tu usunąć: wskazuje je konfiguracja serwisu.");
    }
    memberships
        .findByUserId(user.getId())
        .forEach(m -> teams.remove(m.getOrganization().getSlug(), user.getId()));
    String email = user.getEmail();
    String name = user.getDisplayName();
    user.erase("usuniete-" + UUID.randomUUID() + "@konto.invalid", clock.instant());
    users.flush();
    for (String table : OWN_TABLES) {
      jdbc.sql("delete from " + table + " where user_id = :id").param("id", userId).update();
    }
    // Zgłoszenie treści zostaje do końca swojego okresu, ale już bez związku z kontem.
    jdbc.sql("update content_report set reporter_id = null where reporter_id = :id")
        .param("id", userId)
        .update();
    jdbc.sql("delete from user_entities where name = :email").param("email", email).update();
    jdbc.sql("delete from outbox_email where recipient = :email").param("email", email).update();
    events.publishEvent(
        new AccountMail(
            email,
            "Usunięto konto w Incydentariuszu",
            """
            Cześć, %s!

            Twoje konto w serwisie %s zostało usunięte razem z danymi. Wpisy, które powstały w \
            organizacjach, zostały bez Twojej nazwy.

            Jeśli to nie Ty, od razu napisz do prowadzących serwis: %s
            """
                .formatted(name, properties.baseUrl(), properties.baseUrl() + "/contact")));
  }

  private List<Map<String, Object>> rows(String sql, long userId) {
    return jdbc.sql(sql).param("id", userId).query().listOfRows().stream()
        .map(AccountDataService::readable)
        .toList();
  }

  private static Map<String, Object> readable(Map<String, Object> row) {
    Map<String, Object> result = new LinkedHashMap<>();
    row.forEach((key, value) ->
        result.put(key, value instanceof Timestamp t ? t.toInstant().toString() : value));
    return result;
  }
}
