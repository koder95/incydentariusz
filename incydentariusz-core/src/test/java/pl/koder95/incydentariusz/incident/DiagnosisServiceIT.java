package pl.koder95.incydentariusz.incident;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static pl.koder95.incydentariusz.TestData.uniqueSlug;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.testcontainers.junit.jupiter.Testcontainers;
import pl.koder95.incydentariusz.PostgresTestcontainersConfiguration;
import pl.koder95.incydentariusz.TestData;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;
import pl.koder95.incydentariusz.user.Role;

@SpringBootTest
@Import(PostgresTestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class DiagnosisServiceIT {

  @Autowired DiagnosisService diagnosis;
  @Autowired IncidentService incidents;
  @Autowired OrganizationService organizations;
  @Autowired AppUserRepository users;

  AppUser analyst;
  String org;
  IncidentId id;
  final Instant now = Instant.now().minusSeconds(60);

  @BeforeEach
  void setUp() {
    analyst = TestData.user(users, Role.READER);
    org = uniqueSlug();
    organizations.create(org, "Organizacja diagnozy", analyst);
    organizations.createGroup(org, "web", "Aplikacje webowe", null);
    id = draft();
  }

  @Test
  void timelineIsOrderedByTimeOfTheEventAndEditable() {
    diagnosis.addEntry(id, TimelineEntryType.ANALYSIS, now, " Drugi ", analyst);
    long first =
        diagnosis
            .addEntry(
                id, TimelineEntryType.DETECTION, now.minus(Duration.ofHours(2)), "Pierwszy", null)
            .getId();
    assertThat(current().timeline())
        .extracting(TimelineEntry::getTextMd)
        .containsExactly("Pierwszy", "Drugi");
    assertThat(current().timeline().getLast().getAuthor().getId()).isEqualTo(analyst.getId());

    diagnosis.changeEntry(
        id, first, TimelineEntryType.NOTE, now.plusSeconds(1), false, "Zmieniony");
    assertThat(current().timeline())
        .extracting(TimelineEntry::getTextMd)
        .containsExactly("Drugi", "Zmieniony");
    diagnosis.removeEntry(id, first);
    assertThat(current().timeline()).hasSize(1);
  }

  @Test
  void entriesWithoutTimeComeFirstInTheirDay() {
    Instant noon = Instant.parse("2026-03-07T11:00:00Z");
    diagnosis.addEntry(id, TimelineEntryType.NOTE, noon.minusSeconds(7200), "Rano", analyst);
    diagnosis.addEntry(id, TimelineEntryType.NOTE, noon, true, "Kiedyś", analyst);
    diagnosis.addEntry(id, TimelineEntryType.NOTE, noon.minusSeconds(50_000), "Wczoraj", analyst);
    assertThat(current().timeline())
        .extracting(TimelineEntry::getTextMd)
        .containsExactly("Wczoraj", "Kiedyś", "Rano");

    // Dzisiejszy dzień można podać o każdej porze, jutrzejszego nie.
    Instant today =
        LocalDate.now(ZoneId.of("Europe/Warsaw"))
            .atTime(12, 0)
            .atZone(ZoneId.of("Europe/Warsaw"))
            .toInstant();
    diagnosis.addEntry(id, TimelineEntryType.NOTE, today, true, "Dziś", analyst);
    Instant tomorrow = today.plus(Duration.ofDays(1));
    assertThatThrownBy(
            () -> diagnosis.addEntry(id, TimelineEntryType.NOTE, tomorrow, true, "Jutro", analyst))
        .hasMessageContaining("przyszłości");
  }

  @Test
  void timelineRejectsFutureEmptyAndIncompleteEntries() {
    Instant tomorrow = now.plus(Duration.ofDays(1));
    assertThatThrownBy(
            () -> diagnosis.addEntry(id, TimelineEntryType.NOTE, tomorrow, "Plan", analyst))
        .hasMessageContaining("przyszłości");
    assertThatThrownBy(() -> diagnosis.addEntry(id, TimelineEntryType.NOTE, now, " ", analyst))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> diagnosis.addEntry(id, null, now, "Bez fazy", analyst))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> diagnosis.addEntry(id, TimelineEntryType.NOTE, null, "x", analyst))
        .isInstanceOf(RuleViolationException.class);
    assertThat(current().timeline()).isEmpty();
  }

  @Test
  void iocIsNormalizedAndUniqueWithinIncident() {
    long ip = diagnosis.addIoc(id, IocType.IP, "203[.]0[.]113[.]9", " C2 ").getId();
    assertThatThrownBy(() -> diagnosis.addIoc(id, IocType.IP, "203.0.113.9", null))
        .hasMessageContaining("ma już");
    // Zapis bez zmiany wartości nie koliduje sam ze sobą, a inny incydent może mieć to samo.
    assertThat(diagnosis.changeIoc(id, ip, IocType.IP, "203.0.113.9", null).getNote()).isNull();
    assertThat(diagnosis.addIoc(draft(), IocType.IP, "203.0.113.9", null).getId()).isNotNull();
    assertThatThrownBy(() -> diagnosis.addIoc(id, IocType.OTHER, "Mutex", " "))
        .hasMessageContaining("notatce");
    diagnosis.removeIoc(id, ip);
    assertThat(current().iocs()).isEmpty();
  }

  @Test
  void referencesRequireLabelAndHttps() {
    long source = diagnosis.addReference(id, "CERT", "https://cert.example/raport").getId();
    for (String url : new String[] {"http://cert.example", "javascript:alert(1)", "", null}) {
      assertThatThrownBy(() -> diagnosis.addReference(id, "Zły adres", url))
          .isInstanceOf(RuleViolationException.class);
    }
    assertThatThrownBy(() -> diagnosis.addReference(id, " ", "https://cert.example"))
        .isInstanceOf(RuleViolationException.class);
    diagnosis.changeReference(id, source, "CERT 2", "https://cert.example/2");
    assertThat(current().references())
        .extracting(IncidentReference::getLabel)
        .containsExactly("CERT 2");
    diagnosis.removeReference(id, source);
    assertThat(current().references()).isEmpty();
  }

  @Test
  void entriesOfOtherIncidentAreNotFound() {
    long entry = diagnosis.addEntry(id, TimelineEntryType.NOTE, now, "Mój", analyst).getId();
    long ioc = diagnosis.addIoc(id, IocType.FILE, "a.exe", null).getId();
    long source = diagnosis.addReference(id, "CERT", "https://cert.example").getId();
    IncidentId other = draft();
    assertThatThrownBy(() -> diagnosis.removeEntry(other, entry))
        .isInstanceOf(ResourceNotFoundException.class);
    assertThatThrownBy(() -> diagnosis.removeIoc(other, ioc))
        .isInstanceOf(ResourceNotFoundException.class);
    assertThatThrownBy(() -> diagnosis.removeReference(other, source))
        .isInstanceOf(ResourceNotFoundException.class);
  }

  @Test
  void hiddenWorkDoesNotChangePublicUpdateDate() {
    incidents.changeStatus(id, IncidentStatus.PUBLISHED, analyst);
    Instant published = incidents.get(id).getUpdatedAt();
    diagnosis.addIoc(id, IocType.FILE, "a.exe", null);
    Instant visible = incidents.get(id).getUpdatedAt();
    assertThat(visible).isAfter(published);

    incidents.hideDetails(id, true);
    Instant hidden = incidents.get(id).getUpdatedAt();
    diagnosis.addIoc(id, IocType.FILE, "b.exe", null);
    assertThat(incidents.get(id).getUpdatedAt()).isEqualTo(hidden);
  }

  @Test
  void deletingDraftRemovesDiagnosis() {
    diagnosis.addEntry(id, TimelineEntryType.NOTE, now, "Do usunięcia", analyst);
    diagnosis.addIoc(id, IocType.FILE, "a.exe", null);
    diagnosis.addReference(id, "CERT", "https://cert.example");
    Incident removed = incidents.get(id);
    incidents.deleteDraft(id);
    assertThat(diagnosis.of(removed).timeline()).isEmpty();
    assertThat(diagnosis.of(removed).iocs()).isEmpty();
    assertThat(diagnosis.of(removed).references()).isEmpty();
  }

  private Diagnosis current() {
    return diagnosis.of(incidents.get(id));
  }

  private IncidentId draft() {
    return incidents
        .create(
            org,
            "web",
            new IncidentDetails(
                "Diagnoza", null, null, Severity.HIGH, null, Instant.now(), null, Set.of()),
            analyst)
        .getIncidentId();
  }
}
