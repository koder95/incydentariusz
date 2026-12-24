package pl.koder95.incydentariusz.web;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pl.koder95.incydentariusz.access.AccessPolicy;
import pl.koder95.incydentariusz.account.AccountDataService;
import pl.koder95.incydentariusz.common.DomainException;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.federation.CentralLink;
import pl.koder95.incydentariusz.federation.CentralOutbox;
import pl.koder95.incydentariusz.federation.CentralSync;
import pl.koder95.incydentariusz.federation.InformantService;
import pl.koder95.incydentariusz.federation.SyncProperties;
import pl.koder95.incydentariusz.incident.AffectedDecision;
import pl.koder95.incydentariusz.incident.AffectedService;
import pl.koder95.incydentariusz.incident.ErasableField;
import pl.koder95.incydentariusz.incident.HideRequest;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.incident.IncidentQuery;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.incident.IncidentStatus;
import pl.koder95.incydentariusz.moderation.ContentModeration;
import pl.koder95.incydentariusz.moderation.ContentReport;
import pl.koder95.incydentariusz.moderation.ContentReportService;
import pl.koder95.incydentariusz.moderation.ReportDecision;
import pl.koder95.incydentariusz.organization.ReservedSlugService;
import pl.koder95.incydentariusz.user.AccountService;
import pl.koder95.incydentariusz.user.AppUser;
import pl.koder95.incydentariusz.user.AppUserRepository;
import pl.koder95.incydentariusz.user.Role;
import pl.koder95.incydentariusz.user.TotpService;
import pl.koder95.incydentariusz.web.security.CurrentAccount;
import pl.koder95.incydentariusz.web.view.Chip;
import pl.koder95.incydentariusz.web.view.ViewMapper;
import pl.koder95.incydentariusz.web.view.Views.ModerationItem;
import pl.koder95.incydentariusz.web.view.Views.ReservedSlug;
import pl.koder95.incydentariusz.web.view.Views.SyncInformant;
import pl.koder95.incydentariusz.web.view.Views.SyncItem;
import pl.koder95.incydentariusz.web.view.Views.SyncState;
import pl.koder95.incydentariusz.web.view.Views.Tab;
import pl.koder95.incydentariusz.web.view.Views.User;

/** Panel administracyjny: moderacja szkiców, konta, zastrzeżone slugi i synchronizacja. */
@Controller
@RequestMapping("/admin")
class AdminController {

  private final IncidentService incidents;
  private final ReservedSlugService reservedSlugs;
  private final AppUserRepository users;
  private final ViewMapper views;
  private final InformantService informants;
  private final CentralSync centralSync;
  private final CentralLink centralLink;
  private final CentralOutbox centralOutbox;
  private final SyncProperties syncProperties;
  private final AccountService accounts;
  private final TotpService totp;
  private final AccessPolicy access;
  private final CurrentAccount account;
  private final AffectedService affected;
  private final AccountDataService accountData;
  private final ContentReportService contentReports;
  private final ContentModeration moderation;

  AdminController(
      IncidentService incidents,
      ReservedSlugService reservedSlugs,
      AppUserRepository users,
      ViewMapper views,
      InformantService informants,
      CentralSync centralSync,
      CentralLink centralLink,
      CentralOutbox centralOutbox,
      SyncProperties syncProperties,
      AccountService accounts,
      TotpService totp,
      AccessPolicy access,
      CurrentAccount account,
      AffectedService affected,
      AccountDataService accountData,
      ContentReportService contentReports,
      ContentModeration moderation) {
    this.contentReports = contentReports;
    this.moderation = moderation;
    this.accountData = accountData;
    this.affected = affected;
    this.accounts = accounts;
    this.totp = totp;
    this.access = access;
    this.account = account;
    this.incidents = incidents;
    this.reservedSlugs = reservedSlugs;
    this.users = users;
    this.views = views;
    this.informants = informants;
    this.centralSync = centralSync;
    this.centralLink = centralLink;
    this.centralOutbox = centralOutbox;
    this.syncProperties = syncProperties;
  }

  @GetMapping
  String moderation(Model model) {
    model.addAttribute("pageTitle", "Moderacja");
    model.addAttribute("queue", queue());
    model.addAttribute("users", users());
    tabs(model, "moderation");
    return "admin/moderation";
  }

  @GetMapping("/sync")
  String sync(Model model) {
    model.addAttribute("pageTitle", "Synchronizacja");
    model.addAttribute("central", affected.isModerated());
    model.addAttribute("sync", affected.isModerated() ? null : syncState());
    model.addAttribute(
        "informants",
        informants.list().stream()
            .map(i ->
                new SyncInformant(
                    i.getCode(),
                    i.getName(),
                    Chip.of(i.getStatus()),
                    i.getLastSyncAt() == null ? null : views.display(i.getLastSyncAt())))
            .toList());
    tabs(model, "sync");
    return "admin/sync";
  }

  /** Uruchamia przebieg od razu. Trwa w tle, bo centrala może odpowiadać długo. */
  @PostMapping("/sync/run")
  String runSync(RedirectAttributes redirect) {
    AccessPolicy.require(access.isAdmin(account.get()));
    if (centralSync.isEnabled()) {
      Thread.startVirtualThread(centralSync::run);
      redirect.addFlashAttribute(
          "flash", "Uruchomiono synchronizację. Odśwież stronę, żeby zobaczyć wynik.");
    } else {
      redirect.addFlashAttribute("flashError", "Synchronizacja nie jest skonfigurowana.");
    }
    return "redirect:/admin/sync";
  }

  private SyncState syncState() {
    CentralLink.State state = centralLink.state();
    return new SyncState(
        state.informant(),
        syncProperties.centralUrl(),
        centralSync.isEnabled(),
        syncProperties.isConfigured() ? null : "INCYDENTARIUSZ_INFORMANT_TOKEN",
        syncProperties.shareHiddenDetails(),
        syncProperties.shareAttachments(),
        state.attemptAt() == null ? null : views.display(state.attemptAt()),
        state.successAt() == null ? null : views.display(state.successAt()),
        state.error(),
        centralOutbox.countWaiting(),
        centralOutbox.waiting(50).stream()
            .map(w -> new SyncItem(w.publicId(), w.title(), w.attempts(), w.error()))
            .toList());
  }

  /** Powiązania incydentów z obcymi organizacjami, o których rozstrzyga centrala (R-INC-12). */
  @GetMapping("/affected")
  String affected(Model model) {
    AccessPolicy.require(access.canModerateAffected(account.get()));
    model.addAttribute("pageTitle", "Powiązania");
    model.addAttribute(
        "links",
        affected.forModeration().stream()
            .map(a ->
                new AffectedLink(
                    a.getId(),
                    a.getIncident().getPublicId(),
                    a.getIncident().getTitle(),
                    a.getIncident().getOwnerOrganization().getName(),
                    a.getName(),
                    switch (a.getStatus()) {
                      case PENDING -> "Czeka na potwierdzenie";
                      case CONFIRMED -> "Potwierdzone";
                      case REJECTED -> "Odrzucone przez organizację";
                    },
                    a.isConfirmed(),
                    a.isHidden(),
                    a.getHideRequest() == HideRequest.PENDING,
                    a.getHideReason() == null ? "" : a.getHideReason()))
            .toList());
    tabs(model, "affected");
    return "admin/affected";
  }

  @PostMapping("/affected/{id}")
  String moderateAffected(
      @PathVariable long id, @RequestParam AffectedDecision decision, RedirectAttributes redirect) {
    AccessPolicy.require(access.canModerateAffected(account.get()));
    try {
      affected.moderate(id, decision, account.get());
      redirect.addFlashAttribute(
          "flash",
          switch (decision) {
            case CONFIRM -> "Potwierdzono powiązanie.";
            case HIDE -> "Ukryto powiązanie.";
            case SHOW -> "Przywrócono widoczność powiązania.";
            case DECLINE_HIDE -> "Odmówiono ukrycia powiązania.";
            case SEVER -> "Zerwano powiązanie.";
          });
    } catch (DomainException e) {
      if (e instanceof ResourceNotFoundException) {
        throw e;
      }
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return "redirect:/admin/affected";
  }

  /**
   * Powiązanie do rozstrzygnięcia.
   *
   * @param subject wskazana organizacja albo jej projekt
   * @param reason uzasadnienie wniosku o ukrycie; puste, gdy go nie podano
   */
  record AffectedLink(
      long id,
      String publicId,
      String title,
      String owner,
      String subject,
      String status,
      boolean confirmed,
      boolean hidden,
      boolean hideRequested,
      String reason) {}

  /** Zgłoszenia treści (R-LAW-6) i zablokowane incydenty (R-LAW-7). */
  @GetMapping("/reports")
  String reports(Model model) {
    AccessPolicy.require(access.canModerateContent(account.get()));
    model.addAttribute("pageTitle", "Zgłoszenia treści");
    List<Report> all = contentReports.list().stream().map(this::report).toList();
    model.addAttribute("open", all.stream().filter(r -> r.decision() == null).toList());
    model.addAttribute("decided", all.stream().filter(r -> r.decision() != null).toList());
    model.addAttribute(
        "blocked",
        incidents
            .search(
                IncidentQuery.builder().onlyBlocked(true).build(),
                PageRequest.of(0, IncidentController.PAGE_SIZE))
            .map(i ->
                new BlockedIncident(
                    i.getPublicId(),
                    i.getTitle(),
                    views.display(i.getBlockedAt()),
                    i.getBlockReason()))
            .getContent());
    tabs(model, "reports");
    return "admin/reports";
  }

  @PostMapping("/reports/{id}")
  String decideReport(
      @PathVariable long id,
      @RequestParam ReportDecision decision,
      @RequestParam(defaultValue = "") String justification,
      RedirectAttributes redirect) {
    AccessPolicy.require(access.canModerateContent(account.get()));
    return moderate(
        () -> contentReports.decide(id, decision, justification),
        "Rozpatrzono zgłoszenie nr " + id + ".",
        "/admin/reports",
        redirect);
  }

  @PostMapping("/incidents/{publicId}/{action:block|unblock}")
  String block(
      @PathVariable String publicId,
      @PathVariable String action,
      @RequestParam(defaultValue = "") String justification,
      RedirectAttributes redirect) {
    AccessPolicy.require(access.canModerateContent(account.get()));
    IncidentId id = incidentId(publicId);
    boolean block = "block".equals(action);
    return moderate(
        () -> {
          if (block) {
            moderation.block(id, justification);
          } else {
            moderation.unblock(id, justification);
          }
        },
        block ? "Zablokowano incydent." : "Zdjęto blokadę incydentu.",
        "/incidents/" + id.format(),
        redirect);
  }

  /** Usuwa treść wskazanych pól, także z historii zmian. */
  @PostMapping("/incidents/{publicId}/erase")
  String erase(
      @PathVariable String publicId,
      @RequestParam(required = false) Set<ErasableField> fields,
      @RequestParam(defaultValue = "") String justification,
      RedirectAttributes redirect) {
    AppUser admin = account.get();
    AccessPolicy.require(access.canModerateContent(admin));
    IncidentId id = incidentId(publicId);
    return moderate(
        () -> moderation.erase(id, fields == null ? Set.of() : fields, justification, admin),
        "Usunięto treść wskazanych pól, także z historii zmian.",
        "/incidents/" + id.format(),
        redirect);
  }

  private static IncidentId incidentId(String publicId) {
    return IncidentId.tryParse(publicId)
        .orElseThrow(() -> new ResourceNotFoundException("Nie ma incydentu " + publicId + "."));
  }

  private static String moderate(
      Runnable action, String done, String back, RedirectAttributes redirect) {
    try {
      action.run();
      redirect.addFlashAttribute("flash", done);
    } catch (ResourceNotFoundException e) {
      throw e;
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return "redirect:" + back;
  }

  private Report report(ContentReport r) {
    return new Report(
        r.id(),
        r.path(),
        r.incident(),
        r.incidentPublic(),
        r.reason().label(),
        r.explanation(),
        r.reporterName() == null ? "bez podpisu" : r.reporterName(),
        r.reporterEmail(),
        views.display(r.createdAt()),
        r.decision() == null ? null : r.decision().label(),
        r.justification(),
        r.decidedAt() == null ? null : views.display(r.decidedAt()));
  }

  /**
   * Zgłoszenie treści.
   *
   * @param blockable czy można zablokować wskazany incydent
   * @param decision {@code null}, dopóki czeka
   */
  record Report(
      long id,
      String path,
      String incident,
      boolean blockable,
      String reason,
      String explanation,
      String reporter,
      String email,
      String at,
      String decision,
      String justification,
      String decidedAt) {}

  record BlockedIncident(String publicId, String title, String since, String reason) {}

  @GetMapping("/reserved-slugs")
  String reservedSlugs(Model model) {
    model.addAttribute("pageTitle", "Zastrzeżone slugi");
    model.addAttribute("slugs", slugs());
    tabs(model, "slugs");
    return "admin/reserved-slugs";
  }

  @PostMapping("/reserved-slugs")
  String reserveSlug(
      @RequestParam String slug,
      @RequestParam(required = false) String reason,
      RedirectAttributes redirect) {
    AccessPolicy.require(access.isAdmin(account.get()));
    try {
      String reserved = reservedSlugs.reserve(slug, null, reason).getSlug();
      redirect.addFlashAttribute(
          "flash", "Zastrzeżono slug " + reserved.toUpperCase(Locale.ROOT) + ".");
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return "redirect:/admin/reserved-slugs";
  }

  @PostMapping("/reserved-slugs/{slug}/release")
  String releaseSlug(@PathVariable String slug, RedirectAttributes redirect) {
    AccessPolicy.require(access.isAdmin(account.get()));
    try {
      reservedSlugs.release(slug);
      redirect.addFlashAttribute("flash", "Zwolniono slug " + slug.toUpperCase(Locale.ROOT) + ".");
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return "redirect:/admin/reserved-slugs";
  }

  @PostMapping("/users/{id}/enabled")
  String enableAccount(
      @PathVariable long id, @RequestParam boolean enabled, RedirectAttributes redirect) {
    AppUser admin = account.get();
    AccessPolicy.require(access.isAdmin(admin));
    try {
      AppUser changed = accounts.setEnabled(id, enabled, admin);
      redirect.addFlashAttribute(
          "flash", (enabled ? "Włączono konto: " : "Wyłączono konto: ") + changed.getEmail());
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return "redirect:/admin";
  }

  /** Usuwa konto na wniosek osoby, która nie może zrobić tego sama (R-LAW-4). */
  @PostMapping("/users/{id}/delete")
  String deleteAccount(@PathVariable long id, RedirectAttributes redirect) {
    AccessPolicy.require(access.isAdmin(account.get()));
    try {
      accountData.delete(id);
      redirect.addFlashAttribute(
          "flash", "Usunięto konto i dane osobowe. Wpisy zostały bez autora.");
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return "redirect:/admin";
  }

  /** Wyłącza kody osobie, która straciła telefon i kody zapasowe (R-AUTH-12). */
  @PostMapping("/users/{id}/codes/disable")
  String disableCodes(@PathVariable long id, RedirectAttributes redirect) {
    AppUser admin = account.get();
    AccessPolicy.require(access.isAdmin(admin));
    try {
      redirect.addFlashAttribute(
          "flash", "Wyłączono weryfikację kodem: " + totp.disableFor(id, admin).getEmail());
    } catch (DomainException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
    }
    return "redirect:/admin";
  }

  private List<ModerationItem> queue() {
    return incidents
        .search(
            IncidentQuery.builder().includeDrafts(true).status(IncidentStatus.DRAFT).build(),
            PageRequest.of(0, IncidentController.PAGE_SIZE))
        .map(i ->
            new ModerationItem(
                i.getPublicId(),
                i.getTitle(),
                i.getAuthor() == null ? "—" : i.getAuthor().getDisplayName(),
                views.display(i.getCreatedAt())))
        .getContent();
  }

  private List<User> users() {
    AppUser viewer = account.get();
    Set<Long> withCodes = totp.enabledAccounts();
    return users.findByDeletedAtIsNullOrderByCreatedAtAscIdAsc().stream()
        .map(u -> user(u, viewer, withCodes.contains(u.getId())))
        .toList();
  }

  private User user(AppUser user, AppUser viewer, boolean codes) {
    String role = user.getRole() == Role.ADMIN ? "Administrator" : "Czytelnik";
    if (user.isServiceOwner()) {
      role = "Właściciel serwisu";
    } else if (!user.isEmailVerified()) {
      role += " (niepotwierdzony)";
    }
    boolean self = viewer != null && Objects.equals(viewer.getId(), user.getId());
    return new User(
        user.getId(),
        user.getDisplayName(),
        user.getEmail(),
        role,
        views.display(user.getCreatedAt()),
        user.isEnabled(),
        codes && !self,
        !self && !user.isServiceOwner(),
        !self && user.getRole() != Role.ADMIN);
  }

  private List<ReservedSlug> slugs() {
    return reservedSlugs.list().stream()
        .map(s ->
            new ReservedSlug(
                s.getSlug().toUpperCase(Locale.ROOT),
                s.getOwner() == null ? "Właściciel serwisu" : s.getOwner().getDisplayName(),
                s.getReason(),
                views.display(s.getCreatedAt()),
                !reservedSlugs.isPermanent(s.getSlug())))
        .toList();
  }

  private void tabs(Model model, String active) {
    model.addAttribute(
        "tabs",
        Stream.of(
                new Tab("Moderacja", "/admin", "moderation".equals(active), queue().size()),
                new Tab(
                    "Zgłoszenia treści",
                    "/admin/reports",
                    "reports".equals(active),
                    contentReports.countOpen()),
                affected.isModerated()
                    ? new Tab(
                        "Powiązania",
                        "/admin/affected",
                        "affected".equals(active),
                        Math.toIntExact(affected.hideRequests()))
                    : null,
                new Tab("Synchronizacja", "/admin/sync", "sync".equals(active), null),
                new Tab(
                    "Zastrzeżone slugi",
                    "/admin/reserved-slugs",
                    "slugs".equals(active),
                    slugs().size()),
                new Tab("Kategorie", "/admin/categories", false, null))
            .filter(Objects::nonNull)
            .toList());
  }
}
