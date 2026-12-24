package pl.koder95.incydentariusz.web;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pl.koder95.incydentariusz.access.AccessPolicy;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.federation.AssignedOrganizations;
import pl.koder95.incydentariusz.federation.IncidentReception;
import pl.koder95.incydentariusz.federation.Informant;
import pl.koder95.incydentariusz.federation.InformantService;
import pl.koder95.incydentariusz.federation.InformantStatus;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.web.security.CurrentAccount;
import pl.koder95.incydentariusz.web.view.Chip;
import pl.koder95.incydentariusz.web.view.ViewMapper;
import pl.koder95.incydentariusz.web.view.Views;
import pl.koder95.incydentariusz.web.view.Views.Crumb;
import pl.koder95.incydentariusz.web.view.Views.Option;

/**
 * Rejestr informatorów centrali (R-FED-2, R-FED-3): kreator rejestracji, tokeny i przypisane
 * organizacje. Tylko dla administracji (R-ROLE-6); poza centralą rejestru nie ma, więc strony
 * odpowiadają 404.
 */
@Controller
class InformantController {

  private final InformantService informants;
  private final AssignedOrganizations assigned;
  private final IncidentReception reception;
  private final OrganizationService organizations;
  private final OrganizationHeader headers;
  private final AccessPolicy access;
  private final CurrentAccount account;
  private final ViewMapper views;

  InformantController(
      InformantService informants,
      AssignedOrganizations assigned,
      IncidentReception reception,
      OrganizationService organizations,
      OrganizationHeader headers,
      AccessPolicy access,
      CurrentAccount account,
      ViewMapper views) {
    this.informants = informants;
    this.assigned = assigned;
    this.reception = reception;
    this.organizations = organizations;
    this.headers = headers;
    this.access = access;
    this.account = account;
    this.views = views;
  }

  @GetMapping("/informants")
  String list(Model model) {
    requireRegistry();
    model.addAttribute("pageTitle", "Informatorzy");
    model.addAttribute("informants", informants.list().stream().map(this::view).toList());
    return "informants/list";
  }

  @GetMapping("/informants/{code}")
  String detail(@PathVariable String code, Model model) {
    requireRegistry();
    Informant informant = informants.get(code);
    // Jawny token istnieje tylko w atrybucie flash, więc znika po odświeżeniu strony.
    if (!model.containsAttribute("issuedToken")) {
      model.addAttribute("issuedToken", null);
    }
    Set<Long> taken = assigned.ids();
    model.addAttribute("pageTitle", informant.getCode());
    model.addAttribute("informant", view(informant));
    model.addAttribute(
        "received",
        reception.latest(informant, 20).stream()
            .map(r ->
                new Views.ReceivedIncident(
                    r.publicId(), r.title(), r.revision(), views.display(r.at())))
            .toList());
    model.addAttribute("canActivate", informant.getStatus() != InformantStatus.ACTIVE);
    model.addAttribute("canSuspend", informant.getStatus() == InformantStatus.ACTIVE);
    model.addAttribute(
        "assignable",
        organizations.list().stream()
            .filter(o -> !taken.contains(o.getId()))
            .map(o -> new Option(o.getSlug(), o.getName() + " (" + o.getCode() + ")", false))
            .toList());
    model.addAttribute(
        "breadcrumbs",
        List.of(new Crumb("Informatorzy", "/informants"), new Crumb(informant.getCode(), null)));
    return "informants/detail";
  }

  @PostMapping("/informants/{code}")
  String describe(
      @PathVariable String code,
      @RequestParam String name,
      @RequestParam String baseUrl,
      RedirectAttributes redirect) {
    return change(
        code,
        redirect,
        () -> {
          informants.describe(code, name, baseUrl);
          return "Zapisano dane informatora.";
        });
  }

  @PostMapping("/informants/{code}/status")
  String changeStatus(
      @PathVariable String code, @RequestParam boolean active, RedirectAttributes redirect) {
    return change(
        code,
        redirect,
        () -> {
          if (active) {
            informants.activate(code);
            return "Aktywowano informatora.";
          }
          informants.suspend(code);
          return "Zawieszono informatora.";
        });
  }

  @PostMapping("/informants/{code}/token")
  String rotateToken(@PathVariable String code, RedirectAttributes redirect) {
    return change(
        code,
        redirect,
        () -> {
          redirect.addFlashAttribute("issuedToken", informants.rotateToken(code).token());
          return "Wydano nowy token. Poprzedni już nie działa.";
        });
  }

  @PostMapping("/informants/{code}/token/revoke")
  String revokeToken(@PathVariable String code, RedirectAttributes redirect) {
    return change(
        code,
        redirect,
        () -> {
          informants.revokeToken(code);
          return "Unieważniono token.";
        });
  }

  @PostMapping("/informants/{code}/organizations")
  String assign(
      @PathVariable String code, @RequestParam String organization, RedirectAttributes redirect) {
    return change(
        code,
        redirect,
        () -> "Przypisano organizację " + informants.assign(code, organization).getName() + ".");
  }

  @PostMapping("/informants/{code}/organizations/{slug}/remove")
  String unassign(
      @PathVariable String code, @PathVariable String slug, RedirectAttributes redirect) {
    return change(
        code,
        redirect,
        () -> "Zdjęto przypisanie: " + informants.unassign(code, slug).getName() + ".");
  }

  @GetMapping("/orgs/{slug}/informants/new")
  String create(@PathVariable String slug, Model model) {
    requireRegistry();
    return form(organizations.get(slug), "", "", "", null, model);
  }

  /** Tworzy grupę {@code INF}; działa też u informatora, bo tam powstają jej incydenty. */
  @PostMapping("/orgs/{slug}/informants/group")
  String createGroup(@PathVariable String slug, RedirectAttributes redirect) {
    AccessPolicy.require(access.canManageInformants(account.get()));
    Organization organization = organizations.get(slug);
    try {
      organizations.createInformantGroup(organization.getSlug());
      redirect.addFlashAttribute("flash", "Utworzono grupę INF.");
    } catch (RuleViolationException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return "redirect:/orgs/"
        + organization.getSlug()
        + (informants.isAvailable() ? "/informants/new" : "/groups");
  }

  @PostMapping("/orgs/{slug}/informants")
  String register(
      @PathVariable String slug,
      @RequestParam String name,
      @RequestParam String baseUrl,
      @RequestParam(defaultValue = "") String number,
      Model model,
      RedirectAttributes redirect) {
    requireRegistry();
    Organization operator = organizations.get(slug);
    try {
      InformantService.Issued issued =
          informants.register(operator, name, baseUrl, reservedNumber(number));
      redirect.addFlashAttribute("issuedToken", issued.token());
      redirect.addFlashAttribute(
          "flash", "Zarejestrowano informatora " + issued.informant().getCode() + ".");
      return "redirect:/informants/" + issued.informant().getCode();
    } catch (RuleViolationException e) {
      return form(operator, name, baseUrl, number, e.getMessage(), model);
    }
  }

  private String form(
      Organization operator,
      String name,
      String baseUrl,
      String number,
      String error,
      Model model) {
    Views.Org org = headers.org(operator, Map.of());
    List<Option> numbers =
        informants.freeReservedNumbers(operator).stream()
            .map(n ->
                new Option(
                    n.toString(), "INF-%04d (pula KDR)".formatted(n), n.toString().equals(number)))
            .toList();
    model.addAttribute("pageTitle", "Rejestracja informatora · " + org.name());
    model.addAttribute("org", org);
    model.addAttribute("hasInfGroup", informants.hasGroup(operator));
    model.addAttribute("reservedNumbers", numbers);
    model.addAttribute("name", name);
    model.addAttribute("baseUrl", baseUrl);
    model.addAttribute("formError", error);
    model.addAttribute(
        "breadcrumbs",
        List.of(
            new Crumb("Organizacje", "/orgs"),
            new Crumb(org.name(), "/orgs/" + org.slug()),
            new Crumb("Nowy informator", null)));
    return "orgs/informant-new";
  }

  private static Integer reservedNumber(String number) {
    if (number.isBlank()) {
      return null;
    }
    try {
      return Integer.valueOf(number);
    } catch (NumberFormatException e) {
      throw new RuleViolationException("Nieznany numer: " + number);
    }
  }

  /** Wykonuje zmianę i wraca do strony informatora z jej wynikiem. */
  private String change(
      String code, RedirectAttributes redirect, java.util.function.Supplier<String> change) {
    requireRegistry();
    String page = "redirect:/informants/" + informants.get(code).getCode();
    try {
      redirect.addFlashAttribute("flash", change.get());
    } catch (RuleViolationException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return page;
  }

  private void requireRegistry() {
    AccessPolicy.require(access.canManageInformants(account.get()));
    if (!informants.isAvailable()) {
      throw new NotFoundException("informants");
    }
  }

  private Views.Informant view(Informant informant) {
    return new Views.Informant(
        informant.getCode(),
        informant.getName(),
        informant.getOperator().getSlug(),
        informant.getOperator().getName(),
        Chip.of(informant.getStatus()),
        informant.getOrganizations().stream()
            .map(o -> new Views.InformantOrg(o.getSlug(), o.getCode(), o.getName()))
            .toList(),
        informant.getTokenIssuedAt() == null ? null : views.display(informant.getTokenIssuedAt()),
        views.display(informant.getCreatedAt()),
        informant.getBaseUrl(),
        informant.hasReservedNumber(),
        informant.getLastSyncAt() == null ? null : views.display(informant.getLastSyncAt()));
  }
}
