package pl.koder95.incydentariusz.access;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import pl.koder95.incydentariusz.common.ForbiddenException;
import pl.koder95.incydentariusz.incident.DetailsScope;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.organization.MemberRole;
import pl.koder95.incydentariusz.organization.MembershipService;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.task.TeamTask;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.Role;

/**
 * Kto co może zrobić z organizacjami i incydentami. Administrator instancji może wszystko; inni
 * działają w organizacjach, do których należą, zgodnie ze swoją rolą. {@code null} oznacza
 * niezalogowanego.
 */
@Component
public class AccessPolicy {

  private final MembershipService memberships;

  AccessPolicy(MembershipService memberships) {
    this.memberships = memberships;
  }

  /** Administrator instancji. */
  public boolean isAdmin(AppUser user) {
    return user != null && user.isEnabled() && user.getRole() == Role.ADMIN;
  }

  /** Słownik kategorii jest wspólny dla wszystkich organizacji, więc zmienia go administrator. */
  public boolean canEditCategories(AppUser user) {
    return isAdmin(user);
  }

  /** Czy konto należy do organizacji (dowolna rola) albo jest administratorem. */
  public boolean isMember(AppUser user, Organization organization) {
    return has(user, organization, MemberRole.REPORTER);
  }

  /** Zgłaszanie incydentów w organizacji. */
  public boolean canReport(AppUser user, Organization organization) {
    return has(user, organization, MemberRole.REPORTER);
  }

  /** Zgłoszenia do instancji prowadzącej organizację (R-FED-8): widzi je zespół, tak jak szkice. */
  public boolean canSeeRequests(AppUser user, Organization organization) {
    return isMember(user, organization);
  }

  /** Wycofanie i poprawienie zgłoszenia: autor, dopóki jest w zespole, albo analityk. */
  public boolean canChangeRequest(AppUser user, Organization organization, long authorId) {
    return has(user, organization, MemberRole.ANALYST)
        || user != null && user.getId() == authorId && isMember(user, organization);
  }

  /** Zakładanie organizacji: każde włączone konto z potwierdzonym adresem (R-ORG-5). */
  public boolean canCreateOrganization(AppUser user) {
    return isAdmin(user) || user != null && user.isEnabled() && user.isEmailVerified();
  }

  /** Rejestr informatorów, ich tokeny i przypisane organizacje (R-ROLE-6). */
  public boolean canManageInformants(AppUser user) {
    return isAdmin(user);
  }

  /** Znacznik weryfikacji organizacji nadaje i zdejmuje tylko administrator. */
  public boolean canVerifyOrganization(AppUser user) {
    return isAdmin(user);
  }

  /**
   * Organizacje, w których konto ma co najmniej wskazaną rolę. Nie uwzględnia administratora, który
   * może wszystko bez członkostwa.
   */
  public Set<Long> organizationsWithRole(AppUser user, MemberRole needed) {
    if (user == null || !user.isEnabled()) {
      return Set.of();
    }
    return memberships.rolesOf(user).entrySet().stream()
        .filter(e -> e.getValue().includes(needed))
        .map(Map.Entry::getKey)
        .collect(Collectors.toUnmodifiableSet());
  }

  /** Dane, grupy, projekty i członkowie organizacji. */
  public boolean canManage(AppUser user, Organization organization) {
    return has(user, organization, MemberRole.MANAGER);
  }

  /** Potwierdzanie, że organizację dotknął cudzy incydent: jej zarządca. */
  public boolean canDecideAffected(AppUser user, Organization organization) {
    return canManage(user, organization);
  }

  /** Rozstrzyganie w centrali o powiązaniach incydentów z organizacjami: administrator. */
  public boolean canModerateAffected(AppUser user) {
    return isAdmin(user);
  }

  /** Rozpatrywanie zgłoszeń treści, blokowanie i usuwanie treści: administrator (R-LAW-6). */
  public boolean canModerateContent(AppUser user) {
    return isAdmin(user);
  }

  /**
   * Szkice i zablokowane incydenty widzą członkowie organizacji; pozostałe opublikowane są
   * publiczne.
   */
  public boolean canView(AppUser user, Incident incident) {
    return incident.getStatus() != IncidentStatus.DRAFT && !incident.isBlocked()
        || isMember(user, incident.getOwnerOrganization());
  }

  /**
   * Szczegóły incydentu (opis, diagnoza, oś czasu, IoC, CVE/CWE, raport naprawczy). Gdy organizacja
   * je ukryła, widzą je tylko jej członkowie.
   */
  public boolean canSeeDetails(AppUser user, Incident incident) {
    return canView(user, incident)
        && (!incident.isDetailsHidden() || isMember(user, incident.getOwnerOrganization()));
  }

  /**
   * Ukryte szczegóły widoczne dla konta, w postaci do zapytań o wiele incydentów naraz. Odpowiada
   * regule {@link #canSeeDetails}.
   */
  public DetailsScope detailsScope(AppUser user) {
    return new DetailsScope(isAdmin(user), organizationsWithRole(user, MemberRole.REPORTER));
  }

  /**
   * Pełna historia zmian z treścią rewizji: zespół organizacji. Dawna treść mogła powstać w szkicu
   * albo przy ukrytych szczegółach, więc pozostali widzą tylko listę publicznych zmian.
   */
  public boolean canSeeRevisions(AppUser user, Incident incident) {
    return isMember(user, incident.getOwnerOrganization());
  }

  /**
   * Edycja: analityk organizacji albo autor własnego szkicu. Incydentu odebranego od informatora
   * nikt w centrali nie zmienia, także administrator: zmiany przysyła informator (R-FED-4).
   */
  public boolean canEdit(AppUser user, Incident incident) {
    return !incident.isReceived()
        && (has(user, incident.getOwnerOrganization(), MemberRole.ANALYST)
            || isOwnDraft(user, incident));
  }

  /**
   * Załączniki incydentów organizacji: przeglądanie, pobieranie i sama wiedza, że istnieją. Tylko
   * zespół (R-INC-11).
   */
  public boolean canSeeAttachments(AppUser user, Organization organization) {
    return isMember(user, organization);
  }

  /** Dodawanie i usuwanie załączników: kto może edytować incydent. */
  public boolean canAttach(AppUser user, Incident incident) {
    return canEdit(user, incident);
  }

  /** Zadania, przypisania i checklisty incydentów organizacji: tylko zespół (R-TASK-4). */
  public boolean canSeeTasks(AppUser user, Organization organization) {
    return isMember(user, organization);
  }

  /** Tworzenie, zmiana i archiwizacja zadań oraz przypisywanie osób: zarządca. */
  public boolean canManageTasks(AppUser user, Organization organization) {
    return canManage(user, organization);
  }

  /**
   * Odhaczanie kroków zadania: przypisana osoba, która nadal ma wymaganą rolę, albo administrator.
   * Samo przypisanie nie daje prawa do akcji; te sprawdza się osobno.
   */
  public boolean canCheckTask(AppUser user, TeamTask task) {
    return isAdmin(user)
        || has(user, task.getOrganization(), task.getRequiredRole()) && task.isAssigned(user);
  }

  /** Publikacja i zmiany statusu: analityk organizacji. */
  public boolean canChangeStatus(AppUser user, Incident incident) {
    return !incident.isReceived() && has(user, incident.getOwnerOrganization(), MemberRole.ANALYST);
  }

  /**
   * Podpinanie CVE/CWE, stany naprawy, raport naprawczy i wgląd w bieżący (nieopublikowany) stan
   * naprawy: analityk organizacji. Pozostali widzą tylko opublikowany raport (R-VULN-4).
   */
  public boolean canManageVulnerabilities(AppUser user, Incident incident) {
    return !incident.isReceived() && has(user, incident.getOwnerOrganization(), MemberRole.ANALYST);
  }

  /**
   * Zależności projektów organizacji oraz ich CVE/CWE, także sam wgląd: analityk organizacji
   * (R-DEP-3).
   */
  public boolean canManageDependencies(AppUser user, Organization organization) {
    return has(user, organization, MemberRole.ANALYST);
  }

  /** Usunięcie szkicu: analityk organizacji albo autor szkicu. */
  public boolean canDeleteDraft(AppUser user, Incident incident) {
    return incident.getStatus() == IncidentStatus.DRAFT && canEdit(user, incident);
  }

  /** Rzuca {@link ForbiddenException}, gdy {@code allowed} jest fałszywe. */
  public static void require(boolean allowed) {
    if (!allowed) {
      throw new ForbiddenException("Nie masz uprawnień do tej operacji.");
    }
  }

  private boolean isOwnDraft(AppUser user, Incident incident) {
    return incident.getStatus() == IncidentStatus.DRAFT
        && user != null
        && incident.getAuthor() != null
        && Objects.equals(incident.getAuthor().getId(), user.getId())
        && isMember(user, incident.getOwnerOrganization());
  }

  private boolean has(AppUser user, Organization organization, MemberRole needed) {
    if (user == null || !user.isEnabled()) {
      return false;
    }
    if (isAdmin(user)) {
      return true;
    }
    Optional<MemberRole> role = memberships.roleOf(user, organization);
    return role.isPresent() && role.get().includes(needed);
  }
}
