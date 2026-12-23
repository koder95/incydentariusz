package pl.koder95.incydentariusz.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.ui.Model;
import pl.koder95.incydentariusz.access.AccessPolicy;
import pl.koder95.incydentariusz.attachment.AttachmentService;
import pl.koder95.incydentariusz.federation.AssignedOrganizations;
import pl.koder95.incydentariusz.incident.AffectedService;
import pl.koder95.incydentariusz.incident.IncidentStatistics;
import pl.koder95.incydentariusz.organization.MembershipService;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.organization.SlugPolicy;
import pl.koder95.incydentariusz.subscription.SubscriptionService;
import pl.koder95.incydentariusz.task.TaskService;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.web.security.CurrentAccount;
import pl.koder95.incydentariusz.web.view.ViewMapper;
import pl.koder95.incydentariusz.web.view.Views.Crumb;
import pl.koder95.incydentariusz.web.view.Views.Org;
import pl.koder95.incydentariusz.web.view.Views.Tab;

/** Nagłówek stron organizacji: dane, okruszki i zakładki dostępne dla oglądającego. */
@Component
class OrganizationHeader {

  private final OrganizationService organizations;
  private final MembershipService memberships;
  private final IncidentStatistics statistics;
  private final SlugPolicy slugPolicy;
  private final AccessPolicy access;
  private final CurrentAccount account;
  private final ViewMapper views;
  private final SubscriptionService subscriptions;
  private final AffectedService affected;
  private final AttachmentService attachments;
  private final TaskService tasks;
  private final AssignedOrganizations assigned;

  OrganizationHeader(
      OrganizationService organizations,
      MembershipService memberships,
      IncidentStatistics statistics,
      SlugPolicy slugPolicy,
      AccessPolicy access,
      CurrentAccount account,
      ViewMapper views,
      SubscriptionService subscriptions,
      AffectedService affected,
      AttachmentService attachments,
      TaskService tasks,
      AssignedOrganizations assigned) {
    this.assigned = assigned;
    this.organizations = organizations;
    this.memberships = memberships;
    this.statistics = statistics;
    this.slugPolicy = slugPolicy;
    this.access = access;
    this.account = account;
    this.views = views;
    this.subscriptions = subscriptions;
    this.affected = affected;
    this.attachments = attachments;
    this.tasks = tasks;
  }

  /** Uzupełnia model o nagłówek i zakładki organizacji. */
  Org show(Organization organization, Model model, String activeTab) {
    Org org = org(organization, statistics.perOrganization());
    AppUser user = account.get();
    String base = "/orgs/" + org.slug();
    model.addAttribute("org", org);
    model.addAttribute("canManage", access.canManage(user, organization));
    model.addAttribute(
        "follow", SubscriptionController.organization(subscriptions, user, organization));
    List<Tab> tabs =
        new ArrayList<>(
            List.of(
                new Tab("Przegląd", base, "overview".equals(activeTab), null),
                new Tab(
                    "Grupy incydentów",
                    base + "/groups",
                    "groups".equals(activeTab),
                    organizations.groups(org.slug()).size())));
    if (access.isMember(user, organization)) {
      tabs.add(
          new Tab(
              "Zespół",
              base + "/members",
              "members".equals(activeTab),
              memberships.members(org.slug()).size()));
    }
    if (access.canSeeTasks(user, organization)) {
      tabs.add(
          new Tab(
              "Zadania",
              base + "/tasks",
              "tasks".equals(activeTab),
              Math.toIntExact(tasks.count(organization))));
    }
    if (access.canSeeAttachments(user, organization)) {
      tabs.add(
          new Tab(
              "Załączniki",
              base + "/attachments",
              "attachments".equals(activeTab),
              Math.toIntExact(attachments.count(organization))));
    }
    if (access.canDecideAffected(user, organization)) {
      tabs.add(
          new Tab(
              "Wskazania",
              base + "/affected",
              "affected".equals(activeTab),
              Math.toIntExact(affected.pending(organization))));
    }
    model.addAttribute("tabs", tabs);
    model.addAttribute(
        "breadcrumbs", List.of(new Crumb("Organizacje", "/orgs"), new Crumb(org.name(), null)));
    return org;
  }

  /** Organizacja do wyświetlenia. */
  Org org(Organization organization, Map<Long, Long> counts) {
    return views.org(
        organization,
        counts,
        organizations.projects(organization.getSlug()).size(),
        slugPolicy.isReserved(organization.getSlug()),
        access.canManageInformants(account.get())
            ? assigned.informantOf(organization).orElse(null)
            : null);
  }
}
