package pl.koder95.incydentariusz.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.testcontainers.junit.jupiter.Testcontainers;
import pl.koder95.incydentariusz.PostgresTestcontainersConfiguration;
import pl.koder95.incydentariusz.TestData;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentDetails;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.organization.MemberRole;
import pl.koder95.incydentariusz.organization.MembershipService;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.user.AccountMail;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;
import pl.koder95.incydentariusz.user.EmailChangeService;
import pl.koder95.incydentariusz.user.Role;

@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
@RecordApplicationEvents
class AccountDataServiceIT {

  @Autowired AccountDataService data;
  @Autowired EmailChangeService emails;
  @Autowired AppUserRepository users;
  @Autowired MembershipService members;
  @Autowired OrganizationService organizations;
  @Autowired IncidentService incidents;
  @Autowired JdbcClient jdbc;
  @Autowired ApplicationEvents events;

  @Test
  void erasedAccountLeavesNoTraceInAnyTable() {
    String email = TestData.uniqueSlug() + "@example.test";
    String name = "Nazwa " + TestData.uniqueSlug();
    AppUser user = person(email, name);
    Organization org = organization(person());
    members.add(org.getSlug(), email, MemberRole.ANALYST);
    Incident incident = report(org, user);
    long id = user.getId();
    jdbc.sql(
            """
            insert into subscription
              (user_id, target_type, target_id, channel, unsubscribe_token, created_at)
            values (:id, 'ORGANIZATION', :org, 'IN_APP', :token, now())
            """)
        .param("id", id)
        .param("org", org.getId())
        .param("token", TestData.uniqueSlug())
        .update();
    jdbc.sql(
            """
            insert into outbox_email (recipient, subject, body, status, next_attempt_at, created_at)
            values (:email, 'x', 'x', 'SENT', now(), now())
            """)
        .param("email", email)
        .update();
    jdbc.sql("insert into user_entities (id, name, display_name) values (:id, :email, :name)")
        .param("id", TestData.uniqueSlug())
        .param("email", email)
        .param("name", name)
        .update();
    emails.request(user, "nowy-" + email);
    assertThat(columnsContaining(email)).isNotEmpty();

    data.delete(id);

    assertThat(columnsContaining(email)).isEmpty();
    assertThat(columnsContaining(name)).isEmpty();
    AppUser erased = users.findById(id).orElseThrow();
    assertThat(erased.isEnabled()).isFalse();
    assertThat(erased.getPasswordHash()).isNull();
    assertThat(erased.getDisplayName()).isEqualTo(AppUser.DELETED_NAME);
    assertThat(members.rolesOf(erased)).isEmpty();
    // Wpis organizacji zostaje i nadal wskazuje na wyczyszczone konto.
    assertThat(
            jdbc.sql("select author_id from incident where public_id = :id")
                .param("id", incident.getPublicId())
                .query(Long.class)
                .single())
        .isEqualTo(id);
    assertThat(mailsTo(email)).last().asString().contains("Usunięto konto");
    assertThatThrownBy(() -> data.delete(id)).hasMessageContaining("Nie ma takiego konta");

    // Ten sam adres może wrócić, ale jako nowe konto bez dawnych uprawnień.
    AppUser again = person(email, name);
    assertThat(again.getId()).isNotEqualTo(id);
    assertThat(members.rolesOf(again)).isEmpty();
  }

  @Test
  void lastManagerAndAdministratorCannotBeDeleted() {
    AppUser manager = person();
    Organization org = organization(manager);
    assertThatThrownBy(() -> data.delete(manager.getId()))
        .isInstanceOf(RuleViolationException.class)
        .hasMessageContaining("zarządcę");
    assertThat(users.findById(manager.getId()).orElseThrow().isDeleted()).isFalse();

    members.add(org.getSlug(), person().getEmail(), MemberRole.MANAGER);
    members.add(org.getSlug(), manager.getEmail(), MemberRole.MANAGER);
    data.delete(manager.getId());
    assertThat(users.findById(manager.getId()).orElseThrow().isDeleted()).isTrue();

    AppUser admin = TestData.user(users, Role.ADMIN);
    assertThatThrownBy(() -> data.delete(admin.getId())).isInstanceOf(RuleViolationException.class);
  }

  @Test
  void exportHasOnlyOwnDataWithoutSecrets() {
    AppUser user = person();
    AppUser other = person();
    Organization org = organization(other);
    members.add(org.getSlug(), user.getEmail(), MemberRole.REPORTER);
    Incident own = report(org, user);
    Incident foreign = report(org, other);

    Map<String, Object> export = data.export(user);
    assertThat(export.toString())
        .contains(user.getEmail(), org.getSlug(), own.getPublicId(), "REPORTER")
        .doesNotContain(other.getEmail(), foreign.getPublicId(), "password", "skrot-hasla");
  }

  @Test
  void addressChangesOnlyAfterLinkFromNewMailbox() {
    AppUser user = person();
    String old = user.getEmail();
    String next = "nowy-" + old;
    emails.request(user, " " + next.toUpperCase() + " ");
    assertThat(users.findByEmail(old)).isPresent();
    assertThatThrownBy(() -> emails.request(user, "inny-" + old)).hasMessageContaining("5 minut");
    String token = mailsTo(next).getLast().text().split("token=")[1].lines().findFirst().get();
    assertThat(emails.confirm("nieznany")).isFalse();
    assertThat(emails.confirm(token)).isTrue();
    AppUser changed = users.findByEmail(next).orElseThrow();
    assertThat(changed.getId()).isEqualTo(user.getId());
    assertThat(changed.getCredentialsChangedAt()).isNotNull();
    assertThat(users.findByEmail(old)).isEmpty();
    assertThat(mailsTo(old)).last().asString().contains("Zmieniono adres");
    assertThat(emails.confirm(token)).isFalse();

    // Zajęty adres: bez wiadomości i bez słowa o tym, że konto istnieje.
    AppUser taken = person();
    AppUser asking = person();
    emails.request(asking, taken.getEmail());
    assertThat(mailsTo(taken.getEmail())).isEmpty();
    assertThatThrownBy(
            () -> emails.request(TestData.user(users, Role.ADMIN), TestData.uniqueSlug() + "@a.pl"))
        .isInstanceOf(RuleViolationException.class);
  }

  /** Kolumny tekstowe całej bazy, w których występuje podany tekst. */
  private List<String> columnsContaining(String text) {
    List<String> found = new ArrayList<>();
    jdbc.sql(
            """
            select c.table_name || '.' || c.column_name from information_schema.columns c
            join information_schema.tables t
              on t.table_name = c.table_name and t.table_schema = c.table_schema
            where c.table_schema = 'public' and t.table_type = 'BASE TABLE'
              and c.data_type in ('character varying', 'text')
            """)
        .query(String.class)
        .list()
        .forEach(column -> {
          String[] parts = column.split("\\.");
          int rows =
              jdbc.sql(
                      "select count(*) from \"%s\" where position(:text in \"%s\") > 0"
                          .formatted(parts[0], parts[1]))
                  .param("text", text)
                  .query(Integer.class)
                  .single();
          if (rows > 0) {
            found.add(column);
          }
        });
    return found;
  }

  private List<AccountMail> mailsTo(String email) {
    return events.stream(AccountMail.class).filter(m -> m.email().equals(email)).toList();
  }

  private AppUser person() {
    return person(TestData.uniqueSlug() + "@example.test", "Osoba");
  }

  private AppUser person(String email, String name) {
    AppUser user = new AppUser(email, name, Role.READER, Instant.now());
    user.changePasswordHash("skrot-hasla");
    user.verifyEmail(Instant.now());
    return users.save(user);
  }

  private Organization organization(AppUser manager) {
    String slug = TestData.uniqueSlug();
    Organization org = organizations.create(slug, "Organizacja " + slug, manager);
    organizations.createGroup(slug, "ops", "Operacje", null);
    return org;
  }

  private Incident report(Organization org, AppUser author) {
    return incidents.create(
        org.getSlug(),
        "ops",
        new IncidentDetails(
            "Z checklistą", null, null, Severity.HIGH, null, Instant.now(), null, Set.of()),
        author);
  }
}
