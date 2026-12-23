package pl.koder95.incydentariusz.web;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pl.koder95.incydentariusz.access.AccessPolicy;
import pl.koder95.incydentariusz.attachment.Attachment;
import pl.koder95.incydentariusz.attachment.AttachmentService;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.incident.Incident;
import pl.koder95.incydentariusz.incident.IncidentId;
import pl.koder95.incydentariusz.incident.IncidentService;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.web.security.CurrentAccount;
import pl.koder95.incydentariusz.web.view.Pagers;

/**
 * Dodawanie, pobieranie i usuwanie załączników (R-INC-11); listę pokazuje {@link
 * OrganizationController}. Uprawnienia do organizacji są sprawdzane przed szukaniem załącznika,
 * więc odpowiedź nie zdradza, czy istnieje.
 */
@Controller
class AttachmentController {

  private final AttachmentService attachments;
  private final IncidentService incidents;
  private final OrganizationService organizations;
  private final AccessPolicy access;
  private final CurrentAccount account;

  AttachmentController(
      AttachmentService attachments,
      IncidentService incidents,
      OrganizationService organizations,
      AccessPolicy access,
      CurrentAccount account) {
    this.attachments = attachments;
    this.incidents = incidents;
    this.organizations = organizations;
    this.access = access;
    this.account = account;
  }

  @PostMapping("/incidents/{publicId}/attachments")
  String add(
      @PathVariable String publicId, @RequestParam MultipartFile file, RedirectAttributes redirect)
      throws IOException {
    Incident incident =
        incidents.get(
            IncidentId.tryParse(publicId).orElseThrow(() -> new NotFoundException(publicId)));
    if (!access.canView(account.get(), incident)) {
      throw new NotFoundException(publicId);
    }
    AccessPolicy.require(access.canAttach(account.get(), incident));
    try (InputStream content = file.getInputStream()) {
      Attachment added =
          attachments.add(incident, file.getOriginalFilename(), content, account.get());
      redirect.addFlashAttribute("flash", "Dodano załącznik " + added.getFileName() + ".");
    } catch (RuleViolationException e) {
      redirect.addFlashAttribute("flashError", e.getMessage());
      return "redirect:/incidents/" + incident.getPublicId();
    }
    return "redirect:" + panel(incident);
  }

  @GetMapping("/orgs/{slug}/attachments/{id}")
  ResponseEntity<Resource> download(@PathVariable String slug, @PathVariable long id) {
    Attachment attachment = attachments.get(team(slug), id);
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(attachment.getFormat().mediaType()))
        // Zawsze do pobrania: plik nigdy nie otwiera się w domenie serwisu.
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            ContentDisposition.attachment()
                .filename(attachment.getFileName(), StandardCharsets.UTF_8)
                .build()
                .toString())
        .header("X-Content-Type-Options", "nosniff")
        .body(new FileSystemResource(attachments.file(attachment)));
  }

  @PostMapping("/orgs/{slug}/attachments/{id}/delete")
  String delete(@PathVariable String slug, @PathVariable long id, RedirectAttributes redirect) {
    Organization organization = team(slug);
    Attachment attachment = attachments.get(organization, id);
    AccessPolicy.require(access.canAttach(account.get(), attachment.getIncident()));
    try {
      attachments.delete(organization, id);
      redirect.addFlashAttribute("flash", "Usunięto załącznik " + attachment.getFileName() + ".");
    } catch (ResourceNotFoundException e) {
      // Równoległe usunięcie: skutek jest ten sam.
    }
    return "redirect:" + panel(attachment.getIncident());
  }

  /** Adres panelu z załącznikami jednego incydentu. */
  static String panel(Incident incident) {
    return Pagers.link(
        "/orgs/" + incident.getOwnerOrganization().getSlug() + "/attachments",
        Map.of("incident", incident.getPublicId()));
  }

  /** Organizacja, której załączniki oglądający może widzieć (inaczej 403). */
  private Organization team(String slug) {
    Organization organization = organizations.get(slug);
    AccessPolicy.require(access.canSeeAttachments(account.get(), organization));
    return organization;
  }
}
