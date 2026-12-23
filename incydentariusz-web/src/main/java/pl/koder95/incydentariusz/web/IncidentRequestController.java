package pl.koder95.incydentariusz.web;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pl.koder95.incydentariusz.access.AccessPolicy;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.federation.IncidentRequests;
import pl.koder95.incydentariusz.federation.RequestState;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.web.security.CurrentAccount;
import pl.koder95.incydentariusz.web.view.Chip;
import pl.koder95.incydentariusz.web.view.ViewMapper;
import pl.koder95.incydentariusz.web.view.Views.Crumb;

/**
 * Zgłoszenia przekazane instancjom, które prowadzą organizację (R-FED-8). Istnieją tylko w
 * centrali. Zespół nie dowiaduje się, która to instancja (R-ROLE-6).
 */
@Controller
@RequestMapping(IncidentRequestController.PATH)
class IncidentRequestController {

  static final String PATH = "/incidents/requests";

  private final IncidentRequests requests;
  private final OrganizationService organizations;
  private final AccessPolicy access;
  private final CurrentAccount account;
  private final ViewMapper views;

  IncidentRequestController(
      IncidentRequests requests,
      OrganizationService organizations,
      AccessPolicy access,
      CurrentAccount account,
      ViewMapper views) {
    this.requests = requests;
    this.organizations = organizations;
    this.access = access;
    this.account = account;
    this.views = views;
  }

  /**
   * Zgłoszenie na liście.
   *
   * @param url adres incydentu, gdy centrala już go zna
   * @param draft czy przyjęte zgłoszenie czeka na publikację
   */
  record Row(
      String id,
      String title,
      String target,
      String author,
      String at,
      Chip state,
      String publicId,
      String url,
      boolean draft,
      String note,
      boolean refused,
      boolean taken,
      boolean canCorrect,
      boolean canRemove) {}

  @GetMapping
  String list(Model model) {
    if (!requests.isAvailable()) {
      throw new NotFoundException("zgłoszenia");
    }
    AppUser user = account.get();
    model.addAttribute("pageTitle", "Przekazane zgłoszenia");
    model.addAttribute(
        "breadcrumbs",
        List.of(new Crumb("Incydenty", "/incidents"), new Crumb("Przekazane zgłoszenia", null)));
    model.addAttribute(
        "requests",
        visible(requests, organizations, access, user).stream().map(e -> row(e, user)).toList());
    return "incidents/requests";
  }

  /** Zgłoszenia organizacji, do których zespołu należy konto; administrator widzi wszystkie. */
  static List<IncidentRequests.Entry> visible(
      IncidentRequests requests,
      OrganizationService organizations,
      AccessPolicy access,
      AppUser user) {
    if (user == null || !requests.isAvailable()) {
      return List.of();
    }
    return requests.of(
        organizations.list().stream()
            .filter(o -> access.canSeeRequests(user, o))
            .map(Organization::getId)
            .toList());
  }

  private Row row(IncidentRequests.Entry e, AppUser user) {
    boolean accepted = e.state() == RequestState.ACCEPTED;
    boolean refused = e.state() == RequestState.REFUSED;
    boolean change =
        access.canChangeRequest(user, organizations.get(e.organization()), e.authorId());
    return new Row(
        e.id().toString(),
        e.title(),
        e.organizationName() + (e.group() == null ? "" : " / " + e.group().toUpperCase()),
        e.author(),
        views.display(e.createdAt()),
        Chip.of(e.state()),
        e.publicId(),
        e.known() ? "/incidents/" + e.publicId() : null,
        accepted && !e.known(),
        e.note(),
        refused,
        e.state() == RequestState.WAITING && e.fetched(),
        change && refused,
        change && e.removable());
  }

  @PostMapping("/{id}/remove")
  String remove(@PathVariable UUID id, RedirectAttributes redirect) {
    require(requests, organizations, access, account.get(), id);
    try {
      requests.remove(id);
      redirect.addFlashAttribute("flash", "Usunięto zgłoszenie.");
    } catch (RuleViolationException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return "redirect:" + PATH;
  }

  /** Zgłoszenie, które konto może wycofać lub poprawić; cudze udaje, że go nie ma. */
  static IncidentRequests.Entry require(
      IncidentRequests requests,
      OrganizationService organizations,
      AccessPolicy access,
      AppUser user,
      UUID id) {
    IncidentRequests.Entry entry =
        requests.find(id).orElseThrow(() -> new NotFoundException(id.toString()));
    Organization organization = organizations.get(entry.organization());
    if (!access.canSeeRequests(user, organization)) {
      throw new NotFoundException(id.toString());
    }
    AccessPolicy.require(access.canChangeRequest(user, organization, entry.authorId()));
    return entry;
  }
}
