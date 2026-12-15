package pl.koder95.incydentariusz.web;

import java.util.function.Function;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pl.koder95.incydentariusz.access.AccessPolicy;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.organization.IncidentGroup;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.project.Project;
import pl.koder95.incydentariusz.subscription.FollowedTarget;
import pl.koder95.incydentariusz.subscription.SubscriptionService;
import pl.koder95.incydentariusz.subscription.SubscriptionTarget;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.web.security.CurrentAccount;
import pl.koder95.incydentariusz.web.view.Views.Follow;

/**
 * Subskrybowanie organizacji, projektów, grup i incydentów oraz wypisywanie się linkiem z e-maila.
 */
@Controller
class SubscriptionController {

  private final SubscriptionService subscriptions;
  private final OrganizationService organizations;
  private final IncidentService incidents;
  private final AccessPolicy access;
  private final CurrentAccount account;

  SubscriptionController(
      SubscriptionService subscriptions,
      OrganizationService organizations,
      IncidentService incidents,
      AccessPolicy access,
      CurrentAccount account) {
    this.subscriptions = subscriptions;
    this.organizations = organizations;
    this.incidents = incidents;
    this.access = access;
    this.account = account;
  }

  /** Przycisk subskrypcji organizacji do modelu strony. */
  static Follow organization(SubscriptionService s, AppUser user, Organization o) {
    return new Follow(
        "/orgs/" + o.getSlug(),
        s.isFollowing(user, SubscriptionTarget.ORGANIZATION, o.getId()),
        "Subskrybuj",
        "Subskrybujesz");
  }

  static Follow group(SubscriptionService s, AppUser user, IncidentGroup g) {
    return new Follow(
        "/orgs/" + g.getOrganization().getSlug() + "/groups/" + g.getSlug(),
        s.isFollowing(user, SubscriptionTarget.INCIDENT_GROUP, g.getId()),
        "Subskrybuj grupę",
        "Subskrybujesz grupę");
  }

  static Follow project(SubscriptionService s, AppUser user, Project p) {
    return new Follow(
        "/projects/" + p.getOrganization().getSlug() + "/" + p.getSlug(),
        s.isFollowing(user, SubscriptionTarget.PROJECT, p.getId()),
        "Subskrybuj projekt",
        "Subskrybujesz projekt");
  }

  static Follow incident(SubscriptionService s, AppUser user, Incident i) {
    return new Follow(
        "/incidents/" + i.getPublicId(),
        s.isFollowing(user, SubscriptionTarget.INCIDENT, i.getId()),
        "Obserwuj",
        "Obserwujesz");
  }

  @PostMapping("/orgs/{slug}/{action:subscribe|unsubscribe}")
  String organization(
      @PathVariable String slug, @PathVariable String action, RedirectAttributes redirect) {
    Organization o = organizations.get(slug);
    return toggle(SubscriptionTarget.ORGANIZATION, o.getId(), action, o.getName(), redirect)
        + "/orgs/"
        + o.getSlug();
  }

  @PostMapping("/orgs/{slug}/groups/{group}/{action:subscribe|unsubscribe}")
  String group(
      @PathVariable String slug,
      @PathVariable String group,
      @PathVariable String action,
      RedirectAttributes redirect) {
    IncidentGroup g = organizations.getGroup(slug, group);
    return toggle(SubscriptionTarget.INCIDENT_GROUP, g.getId(), action, g.getName(), redirect)
        + "/orgs/"
        + g.getOrganization().getSlug()
        + "/groups/"
        + g.getSlug();
  }

  @PostMapping("/projects/{org}/{slug}/{action:subscribe|unsubscribe}")
  String project(
      @PathVariable String org,
      @PathVariable String slug,
      @PathVariable String action,
      RedirectAttributes redirect) {
    Project p = organizations.getProject(org, slug);
    return toggle(SubscriptionTarget.PROJECT, p.getId(), action, p.getName(), redirect)
        + "/projects/"
        + p.getOrganization().getSlug()
        + "/"
        + p.getSlug();
  }

  @PostMapping("/incidents/{publicId}/{action:subscribe|unsubscribe}")
  String incident(
      @PathVariable String publicId, @PathVariable String action, RedirectAttributes redirect) {
    Incident i =
        IncidentId.tryParse(publicId)
            .flatMap(incidents::find)
            .filter(found -> access.canView(account.get(), found))
            .orElseThrow(() -> new NotFoundException(publicId));
    return toggle(SubscriptionTarget.INCIDENT, i.getId(), action, i.getPublicId(), redirect)
        + "/incidents/"
        + i.getPublicId();
  }

  private String toggle(
      SubscriptionTarget type, long id, String action, String name, RedirectAttributes redirect) {
    AppUser user = account.get();
    if ("subscribe".equals(action)) {
      subscriptions.follow(user, type, id);
      redirect.addFlashAttribute(
          "flash",
          "Subskrybujesz: %s. Próg ważności i kanał zmienisz w ustawieniach konta."
              .formatted(name));
    } else {
      subscriptions.unfollow(user, type, id);
      redirect.addFlashAttribute("flash", "Nie subskrybujesz już: %s.".formatted(name));
    }
    return "redirect:";
  }

  /** Strona z linku w e-mailu: niczego nie zmienia (skanery poczty otwierają linki). */
  @GetMapping("/unsubscribe")
  String confirmUnsubscribe(@RequestParam(required = false) String token, Model model) {
    model.addAttribute("pageTitle", "Wypisz się z subskrypcji");
    model.addAttribute("token", token);
    model.addAttribute("target", subscriptions.findByToken(token).map(described()).orElse(null));
    model.addAttribute("done", false);
    return "account/unsubscribe";
  }

  /**
   * Wypisanie bez logowania: z formularza strony potwierdzenia albo jednym kliknięciem z klienta
   * poczty (RFC 8058). Uprawnieniem jest token z linku, więc ta ścieżka nie wymaga tokenu CSRF.
   */
  @PostMapping("/unsubscribe")
  String unsubscribe(@RequestParam(required = false) String token, Model model) {
    model.addAttribute("pageTitle", "Wypisano z subskrypcji");
    model.addAttribute("token", token);
    model.addAttribute("target", subscriptions.unsubscribe(token).map(described()).orElse(null));
    model.addAttribute("done", true);
    return "account/unsubscribe";
  }

  private static Function<FollowedTarget, String> described() {
    return FollowedTarget::name;
  }
}
