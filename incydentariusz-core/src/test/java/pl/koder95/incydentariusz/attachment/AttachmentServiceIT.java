package pl.koder95.incydentariusz.attachment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static pl.koder95.incydentariusz.TestData.uniqueSlug;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import pl.koder95.incydentariusz.PostgresTestcontainersConfiguration;
import pl.koder95.incydentariusz.TestData;
import pl.koder95.incydentariusz.access.AccessPolicy;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentDetails;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.incident.Severity;
import pl.koder95.incydentariusz.organization.MemberRole;
import pl.koder95.incydentariusz.organization.MembershipService;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;
import pl.koder95.incydentariusz.user.Role;

@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class AttachmentServiceIT {

  @Autowired AttachmentService attachments;
  @Autowired AttachmentRepository repository;
  @Autowired AttachmentStorage storage;
  @Autowired IncidentService incidents;
  @Autowired OrganizationService organizations;
  @Autowired MembershipService memberships;
  @Autowired AppUserRepository users;
  @Autowired AccessPolicy access;
  @Autowired TransactionTemplate transaction;

  AppUser manager;
  AppUser reporter;
  Organization organization;
  Incident draft;

  @BeforeEach
  void setUp() {
    manager = TestData.user(users, Role.READER);
    reporter = TestData.user(users, Role.READER);
    reporter.verifyEmail(Instant.now());
    users.save(reporter);
    String org = uniqueSlug();
    organization = organizations.create(org, "Z załącznikami", manager);
    organizations.createGroup(org, "web", "Aplikacje webowe", null);
    memberships.add(org, reporter.getEmail(), MemberRole.REPORTER);
    draft = draft(manager);
  }

  @Test
  void storesFindsAndDeletesFile() throws IOException {
    assertThat(attachments.hasAny(draft)).isFalse();
    Attachment added = add(draft, "../Raport 100%.pdf");
    assertThat(added.getFileName()).isEqualTo("Raport 100%.pdf");
    assertThat(added.getSha256()).hasSize(64);
    assertThat(added.getSize()).isEqualTo(AttachmentFiles.pdf().length);
    Path file = attachments.file(attachments.get(organization, added.getId()));
    assertThat(Files.readAllBytes(file)).isEqualTo(AttachmentFiles.pdf());
    assertThat(file.getFileName().toString()).doesNotContain("Raport");
    assertThat(attachments.hasAny(draft)).isTrue();
    assertThat(attachments.count(organization)).isEqualTo(1);

    add(draft(manager), "inny.pdf");
    assertThat(names(null, "")).containsExactly("inny.pdf", "Raport 100%.pdf");
    assertThat(names(draft, "")).containsExactly("Raport 100%.pdf");
    assertThat(names(null, "RAPORT")).containsExactly("Raport 100%.pdf");
    assertThat(names(null, "100%")).containsExactly("Raport 100%.pdf");
    assertThat(names(null, draft.getPublicId())).containsExactly("Raport 100%.pdf");
    assertThat(names(null, "_")).isEmpty();

    // Załącznik innej organizacji wygląda jak nieistniejący.
    Organization other = organizations.create(uniqueSlug(), "Inna", manager);
    assertThatThrownBy(() -> attachments.get(other, added.getId()))
        .isInstanceOf(ResourceNotFoundException.class);
    assertThatThrownBy(() -> attachments.delete(other, added.getId()))
        .isInstanceOf(ResourceNotFoundException.class);

    // Wycofana transakcja nie usuwa pliku.
    transaction.executeWithoutResult(tx -> {
      attachments.delete(organization, added.getId());
      tx.setRollbackOnly();
    });
    assertThat(file).exists();
    attachments.delete(organization, added.getId());
    assertThat(file).doesNotExist();
    assertThat(attachments.hasAny(draft)).isFalse();
  }

  @Test
  void rejectedFileLeavesNothingBehind() {
    Set<String> before = files();
    for (byte[] content : List.of(new byte[0], new byte[] {1, 2, 3})) {
      assertThatThrownBy(() -> attachments.add(draft, "a.pdf", stream(content), manager))
          .isInstanceOf(RuleViolationException.class);
    }
    byte[] large = new byte[(int) AttachmentService.MAX_SIZE + 1];
    assertThatThrownBy(() -> attachments.add(draft, "a.pdf", stream(large), manager))
        .hasMessage("Plik jest za duży. Limit to 10 MB.");
    // Szkic usunięty w trakcie wysyłania.
    incidents.deleteDraft(IncidentId.parse(draft.getPublicId()));
    assertThatThrownBy(() -> add(draft, "a.pdf")).isInstanceOf(ResourceNotFoundException.class);
    assertThat(files()).isEqualTo(before);
  }

  @Test
  void deletingDraftDeletesItsFiles() {
    Path file = attachments.file(add(draft, "a.pdf"));
    Path other = attachments.file(add(draft(manager), "b.pdf"));
    incidents.deleteDraft(IncidentId.parse(draft.getPublicId()));
    assertThat(file).doesNotExist();
    assertThat(other).exists();
    assertThat(names(null, "")).containsExactly("b.pdf");
  }

  @Test
  void onlyTeamSeesAndOnlyEditorsChangeAttachments() {
    AppUser outsider = TestData.user(users, Role.READER);
    AppUser admin = TestData.user(users, Role.ADMIN);
    Incident own = draft(reporter);

    assertThat(access.canSeeAttachments(manager, organization)).isTrue();
    assertThat(access.canSeeAttachments(reporter, organization)).isTrue();
    assertThat(access.canSeeAttachments(admin, organization)).isTrue();
    assertThat(access.canSeeAttachments(outsider, organization)).isFalse();
    assertThat(access.canSeeAttachments(null, organization)).isFalse();

    assertThat(access.canAttach(manager, own)).isTrue();
    assertThat(access.canAttach(admin, own)).isTrue();
    assertThat(access.canAttach(reporter, own)).isTrue();
    assertThat(access.canAttach(reporter, draft)).isFalse();
    assertThat(access.canAttach(outsider, own)).isFalse();
    assertThat(access.canAttach(null, own)).isFalse();
    incidents.changeStatus(IncidentId.parse(own.getPublicId()), IncidentStatus.PUBLISHED, manager);
    Incident published = incidents.get(IncidentId.parse(own.getPublicId()));
    assertThat(access.canAttach(reporter, published)).isFalse();
    assertThat(access.canAttach(manager, published)).isTrue();
  }

  private Attachment add(Incident incident, String name) {
    return attachments.add(incident, name, stream(AttachmentFiles.pdf()), manager);
  }

  private static InputStream stream(byte[] content) {
    return new ByteArrayInputStream(content);
  }

  private List<String> names(Incident incident, String text) {
    return attachments
        .list(organization, incident, text, Pageable.ofSize(20))
        .map(Attachment::getFileName)
        .getContent();
  }

  private Set<String> files() {
    return Set.copyOf(storage.namesOlderThan(Instant.now().plusSeconds(60)));
  }

  private Incident draft(AppUser author) {
    return incidents.create(
        organization.getSlug(),
        "web",
        new IncidentDetails(
            "Z plikiem", null, null, Severity.HIGH, null, Instant.now(), null, Set.of()),
        author);
  }
}
