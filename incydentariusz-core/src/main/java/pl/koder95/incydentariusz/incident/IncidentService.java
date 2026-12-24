package pl.koder95.incydentariusz.incident;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import jakarta.validation.Valid;
import java.time.Clock;
import java.time.Instant;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import pl.koder95.incydentariusz.common.IncydentariuszProperties;
import pl.koder95.incydentariusz.common.ResourceNotFoundException;
import pl.koder95.incydentariusz.common.RuleViolationException;
import pl.koder95.incydentariusz.common.Slugs;
import pl.koder95.incydentariusz.federation.AssignedOrganizations;
import pl.koder95.incydentariusz.organization.IncidentGroup;
import pl.koder95.incydentariusz.organization.Organization;
import pl.koder95.incydentariusz.organization.OrganizationService;
import pl.koder95.incydentariusz.project.Project;
import pl.koder95.incydentariusz.taxonomy.Category;
import pl.koder95.incydentariusz.taxonomy.CategoryRepository;
import pl.koder95.incydentariusz.user.AppUser;

/**
 * Tworzenie, edycja, zmiana statusu i wyszukiwanie incydentów.
 *
 * <p>Uprawnienia sprawdza wcześniej {@code AccessPolicy}; serwis pilnuje reguł domeny.
 */
@Service
@Validated
@Transactional
public class IncidentService {

  /** Górna granica wyników wyszukiwania pełnotekstowego przed nałożeniem pozostałych filtrów. */
  static final int FULL_TEXT_LIMIT = 1000;

  private final IncidentRepository incidents;
  private final IncidentIdGenerator idGenerator;
  private final OrganizationService organizations;
  private final CategoryRepository categories;
  private final JdbcClient jdbc;
  private final Clock clock;
  private final ApplicationEventPublisher events;
  private final EntityManager entityManager;
  private final RevisionService revisions;
  private final AssignedOrganizations assigned;
  private final IncydentariuszProperties properties;

  IncidentService(
      IncidentRepository incidents,
      IncidentIdGenerator idGenerator,
      OrganizationService organizations,
      CategoryRepository categories,
      JdbcClient jdbc,
      Clock clock,
      ApplicationEventPublisher events,
      EntityManager entityManager,
      RevisionService revisions,
      AssignedOrganizations assigned,
      IncydentariuszProperties properties) {
    this.properties = properties;
    this.assigned = assigned;
    this.revisions = revisions;
    this.entityManager = entityManager;
    this.incidents = incidents;
    this.idGenerator = idGenerator;
    this.organizations = organizations;
    this.categories = categories;
    this.jdbc = jdbc;
    this.clock = clock;
    this.events = events;
  }

  /**
   * Tworzy szkic incydentu i nadaje mu identyfikator {@code INC-AAA-BBB-YYYY-NNNN}.
   *
   * @param organizationSlug slug organizacji-właściciela
   * @param groupSlug slug grupy incydentów tej organizacji
   * @param details treść incydentu
   * @param author autor; {@code null}, dopóki nie ma logowania
   * @return nowy incydent w statusie {@link IncidentStatus#DRAFT}
   * @throws RuleViolationException gdy grupa jest zarchiwizowana lub dane są sprzeczne
   * @throws ResourceNotFoundException gdy organizacja, grupa, projekt lub kategoria nie istnieje
   */
  public Incident create(
      String organizationSlug, String groupSlug, @Valid IncidentDetails details, AppUser author) {
    return create(organizationSlug, groupSlug, details, false, author);
  }

  /**
   * Tworzy szkic jak {@link #create(String, String, IncidentDetails, AppUser)}, od razu z wybraną
   * widocznością szczegółów.
   *
   * @param detailsHidden czy ukryć szczegóły przed osobami spoza organizacji
   */
  public Incident create(
      String organizationSlug,
      String groupSlug,
      @Valid IncidentDetails details,
      boolean detailsHidden,
      AppUser author) {
    IncidentGroup group = organizations.getGroup(organizationSlug, groupSlug);
    if (group.isArchived()) {
      throw new RuleViolationException(
          "Grupa %s jest zarchiwizowana i nie przyjmuje nowych incydentów."
              .formatted(group.getCode()));
    }
    assigned.requireLocal(group.getOrganization());
    Incident.checkDates(details, properties.timeZone());
    Instant now = clock.instant();
    IncidentId id = idGenerator.next(group, Year.now(clock).getValue());
    Incident incident = new Incident(id, group, author, now);
    apply(incident, details);
    checkLeakedData(details, incident.getCategories());
    incident.hideDetails(detailsHidden);
    incidents.save(incident);
    revisions.created(incident, author);
    return incident;
  }

  /**
   * Sprawdza treść tak jak {@link #create}, ale nic nie zapisuje.
   *
   * @throws RuleViolationException gdy dane są sprzeczne
   * @throws ResourceNotFoundException gdy projekt, kategoria lub podmiot nie istnieje
   */
  @Transactional(readOnly = true)
  public void check(String organizationSlug, @Valid IncidentDetails details) {
    Incident.checkDates(details, properties.timeZone());
    String project = Slugs.normalize(details.projectSlug());
    if (project != null) {
      organizations.getProject(organizationSlug, project);
    }
    checkLeakedData(details, categories(details));
    for (String reference : details.affected()) {
      String[] slugs = reference.split("/", 2);
      if (slugs.length < 2) {
        organizations.get(slugs[0]);
      } else {
        organizations.getProject(slugs[0], slugs[1]);
      }
    }
  }

  /**
   * Zmienia treść incydentu. Identyfikator, organizacja i grupa pozostają bez zmian.
   *
   * @param id identyfikator incydentu
   * @param details nowa treść
   * @param detailsHidden czy szczegóły mają być ukryte; zapisuje się razem z treścią, więc nowa
   *     treść ani przez chwilę nie jest publiczna
   * @param actor osoba zapisująca zmianę
   * @return zmieniony incydent; zapis bez zmian nie tworzy rewizji ani nie przesuwa daty
   *     aktualizacji
   */
  public Incident update(
      IncidentId id, @Valid IncidentDetails details, boolean detailsHidden, AppUser actor) {
    Incident incident = lock(id);
    Incident.checkDates(details, properties.timeZone());
    apply(incident, details);
    checkLeakedData(details, incident.getCategories());
    incident.hideDetails(detailsHidden);
    recordChange(incident, actor);
    return incident;
  }

  /**
   * Zmienia status incydentu zgodnie z {@link IncidentStatus#allowedTransitions()}.
   *
   * @param id identyfikator incydentu
   * @param target status docelowy
   * @return zmieniony incydent
   * @throws RuleViolationException gdy przejście jest niedozwolone
   */
  public Incident changeStatus(IncidentId id, IncidentStatus target) {
    return changeStatus(id, target, null);
  }

  /**
   * Zmienia status incydentu i powiadamia subskrybentów (po zatwierdzeniu transakcji).
   *
   * @param id identyfikator incydentu
   * @param target status docelowy
   * @param actor konto zmieniające status; nie dostaje powiadomienia o własnej zmianie
   * @return zmieniony incydent
   * @throws RuleViolationException gdy przejście jest niedozwolone
   * @throws WeaknessRequiredException gdy przejście wymaga podpiętego CWE
   */
  public Incident changeStatus(IncidentId id, IncidentStatus target, AppUser actor) {
    Incident incident = lock(id);
    IncidentStatus previous = incident.getStatus();
    if (previous.canTransitionTo(target)
        && previous.needsWeaknessBefore(target)
        && !incidents.hasWeakness(incident.getId())) {
      throw new WeaknessRequiredException(target);
    }
    Instant now = clock.instant();
    incident.changeStatus(target, now);
    recordChange(incident, actor);
    events.publishEvent(
        new IncidentStatusChanged(
            incident.getId(), previous, target, actor == null ? null : actor.getId()));
    return incident;
  }

  /**
   * Ukrywa albo odsłania szczegóły incydentu przed osobami spoza organizacji.
   *
   * @param id identyfikator incydentu
   * @param hidden czy ukryć szczegóły
   * @return zmieniony incydent
   */
  public Incident hideDetails(IncidentId id, boolean hidden) {
    Incident incident = lock(id);
    incident.hideDetails(hidden);
    recordChange(incident, null);
    return incident;
  }

  /**
   * Blokuje opublikowany incydent: od tej chwili widzi go tylko zespół organizacji (R-LAW-7).
   *
   * @param reason uzasadnienie dla zespołu
   * @throws RuleViolationException gdy incydent jest szkicem albo jest już zablokowany
   */
  public Incident block(IncidentId id, String reason) {
    Incident incident = lock(id);
    if (!incident.getStatus().isPublic()) {
      throw new RuleViolationException("Szkicu nie trzeba blokować: widzi go tylko zespół.");
    }
    if (incident.isBlocked()) {
      throw new RuleViolationException("Ten incydent jest już zablokowany.");
    }
    incident.block(reason, clock.instant());
    return incident;
  }

  /** Zdejmuje blokadę. */
  public Incident unblock(IncidentId id) {
    Incident incident = lock(id);
    if (!incident.isBlocked()) {
      throw new RuleViolationException("Ten incydent nie jest zablokowany.");
    }
    incident.unblock();
    return incident;
  }

  /**
   * Usuwa treść pól z incydentu i całej jego historii (R-LAW-7). Historia zapisuje, które pola
   * wyczyszczono, ale nie ich treść.
   */
  public Incident erase(IncidentId id, Set<ErasableField> fields, AppUser actor) {
    if (fields.isEmpty()) {
      throw new RuleViolationException("Wskaż co najmniej jedno pole.");
    }
    Incident incident = lock(id);
    incident.erase(fields);
    revisions.erased(incident, fields, actor);
    incident.touch(clock.instant());
    return incident;
  }

  /**
   * Usuwa szkic. Opublikowanych incydentów się nie usuwa, można je najwyżej odrzucić.
   *
   * @param id identyfikator szkicu
   * @throws RuleViolationException gdy incydent nie jest szkicem
   */
  public void deleteDraft(IncidentId id) {
    Incident incident = get(id);
    if (incident.getStatus() != IncidentStatus.DRAFT) {
      throw new RuleViolationException("Usunąć można tylko szkic incydentu.");
    }
    events.publishEvent(new DraftDeleted(incident.getId()));
    incidents.delete(incident);
  }

  /**
   * Zwraca incydent wraz z organizacją, grupą, projektem i kategoriami.
   *
   * @param id identyfikator incydentu
   * @return incydent
   * @throws ResourceNotFoundException gdy incydent nie istnieje
   */
  @Transactional(readOnly = true)
  public Incident get(IncidentId id) {
    return find(id)
        .orElseThrow(() -> new ResourceNotFoundException("Nie ma incydentu " + id.format() + "."));
  }

  /**
   * Zwraca incydent z blokadą wiersza do końca transakcji i z aktualnym stanem z bazy. Używają jej
   * operacje, których reguły zależą jednocześnie od statusu i podpiętych CWE.
   *
   * @param id identyfikator incydentu
   * @return incydent
   * @throws ResourceNotFoundException gdy incydent nie istnieje
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public Incident lock(IncidentId id) {
    Incident incident = get(id);
    // Odczyt sprzed blokady mógł się zdezaktualizować, dlatego stan jest czytany ponownie.
    entityManager.flush();
    entityManager.refresh(incident, LockModeType.PESSIMISTIC_WRITE);
    return incident;
  }

  /**
   * Szuka incydentu po identyfikatorze.
   *
   * @param id identyfikator incydentu
   * @return incydent albo pusty wynik
   */
  @Transactional(readOnly = true)
  public Optional<Incident> find(IncidentId id) {
    return incidents.findByPublicId(id.format());
  }

  /**
   * Wyszukuje incydenty. Bez wskazanego sortowania wyniki idą od ostatnio wykrytych.
   *
   * @param query kryteria
   * @param pageable strona wyników
   * @return strona incydentów z organizacją, grupą i projektem
   */
  @Transactional(readOnly = true)
  public Page<Incident> search(IncidentQuery query, Pageable pageable) {
    if (pageable.getSort().isUnsorted()) {
      pageable =
          PageRequest.of(
              pageable.getPageNumber(),
              pageable.getPageSize(),
              Sort.by(Sort.Order.desc("detectedAt"), Sort.Order.desc("id")));
    }
    Set<String> iocs = null;
    if (query.ioc() != null && !query.ioc().isBlank()) {
      iocs = IocValues.candidates(query.ioc());
      if (iocs.isEmpty()) {
        return Page.empty(pageable);
      }
    }
    List<Long> textMatches = null;
    String text = query.text() == null ? null : query.text().strip();
    Optional<IncidentId> typedId = IncidentId.tryParse(text);
    if (text != null && !text.isEmpty() && typedId.isEmpty()) {
      textMatches = fullTextMatches(text);
      if (textMatches.isEmpty()) {
        return Page.empty(pageable);
      }
    }
    return incidents.findAll(specification(query, typedId, textMatches, iocs), pageable);
  }

  private List<Long> fullTextMatches(String text) {
    return jdbc.sql(
            """
            select id from incident
            where search_vector @@ websearch_to_tsquery('simple', :text)
              -- Ukryte szczegóły nie mogą wyciekać przez wyniki: tylko tytuł i podsumowanie.
              and (not details_hidden
                or to_tsvector('simple', title || ' ' || coalesce(summary, ''))
                  @@ websearch_to_tsquery('simple', :text))
            order by ts_rank(search_vector, websearch_to_tsquery('simple', :text)) desc
            limit :limit
            """)
        .param("text", text)
        .param("limit", FULL_TEXT_LIMIT)
        .query(Long.class)
        .list();
  }

  private static Specification<Incident> specification(
      IncidentQuery q, Optional<IncidentId> typedId, List<Long> textMatches, Set<String> iocs) {
    return (root, criteria, cb) -> {
      List<Predicate> where = new ArrayList<>();
      typedId.ifPresent(id -> where.add(cb.equal(root.get("publicId"), id.format())));
      if (textMatches != null) {
        where.add(root.get("id").in(textMatches));
      }
      if (iocs != null) {
        Subquery<Long> withIoc = criteria.subquery(Long.class);
        Root<IncidentIoc> ioc = withIoc.from(IncidentIoc.class);
        withIoc.select(ioc.get("incident").get("id")).where(ioc.get("value").in(iocs));
        where.add(root.get("id").in(withIoc));
        // Trafienie zdradzałoby ukryte IoC, więc liczą się tylko szczegóły widoczne dla pytającego.
        DetailsScope scope = q.detailsScope();
        if (!scope.all()) {
          Predicate open = cb.isFalse(root.get("detailsHidden"));
          where.add(
              scope.organizationIds().isEmpty()
                  ? open
                  : cb.or(
                      open, root.get("ownerOrganization").get("id").in(scope.organizationIds())));
        }
      }
      if (!q.includeDrafts()) {
        where.add(cb.notEqual(root.get("status"), IncidentStatus.DRAFT));
      }
      if (q.onlyBlocked()) {
        where.add(cb.isNotNull(root.get("blockedAt")));
      } else if (!q.includeDrafts()) {
        where.add(cb.isNull(root.get("blockedAt")));
      }
      if (!q.excludedOrganizations().isEmpty()) {
        where.add(cb.not(root.get("ownerOrganization").get("id").in(q.excludedOrganizations())));
      }
      if (!q.excludedIncidents().isEmpty()) {
        where.add(cb.not(root.get("id").in(q.excludedIncidents())));
      }
      if (q.severity() != null) {
        where.add(cb.equal(root.get("severity"), q.severity()));
      }
      if (q.status() != null) {
        where.add(cb.equal(root.get("status"), q.status()));
      }
      String org = Slugs.normalize(q.organizationSlug());
      if (org != null) {
        where.add(cb.equal(root.get("ownerOrganization").get("slug"), org));
      }
      String group = Slugs.normalize(q.groupSlug());
      if (group != null) {
        where.add(cb.equal(root.get("group").get("slug"), group));
      }
      String project = Slugs.normalize(q.projectSlug());
      if (project != null) {
        where.add(cb.equal(root.get("project").get("slug"), project));
      }
      String category = Slugs.normalize(q.categorySlug());
      if (category != null) {
        Join<Incident, Category> join = root.join("categories");
        where.add(cb.equal(join.get("slug"), category));
      }
      if (q.detectedFrom() != null) {
        where.add(cb.greaterThanOrEqualTo(root.get("detectedAt"), q.detectedFrom()));
      }
      if (q.detectedTo() != null) {
        where.add(cb.lessThan(root.get("detectedAt"), q.detectedTo()));
      }
      return cb.and(where.toArray(Predicate[]::new));
    };
  }

  /** Nie dotyczy incydentów odebranych od informatora: jego słownik kategorii może być inny. */
  private static void checkLeakedData(IncidentDetails details, Collection<Category> categories) {
    Set<LeakedData> kinds = details.leakedData();
    if (kinds.isEmpty()) {
      if (details.leakedDataNote() != null) {
        throw new RuleViolationException("Zaznacz rodzaj danych, których dotyczy uściślenie.");
      }
      return;
    }
    if (categories.stream().noneMatch(Category::isDataLeak)) {
      throw new RuleViolationException(
          "Rodzaj danych można wskazać tylko przy kategorii dotyczącej wycieku danych.");
    }
    if (kinds.contains(LeakedData.OTHER) && details.leakedDataNote() == null) {
      throw new RuleViolationException("Opisz, jakie są „inne dane”.");
    }
  }

  void apply(Incident incident, IncidentDetails details) {
    Project project = project(incident.getGroup(), details);
    incident.applyDetails(details, project, categories(details));
    incident.applyAffected(affected(incident, details));
  }

  /** Zapisuje rewizję i datę aktualizacji, jeśli coś się zmieniło. */
  private void recordChange(Incident incident, AppUser actor) {
    if (revisions.changed(incident, actor)) {
      incident.touch(clock.instant());
    }
  }

  /** Dodatkowe podmioty; organizacja-właściciel i główny projekt są już w samym incydencie. */
  private List<IncidentAffected.Party> affected(Incident incident, IncidentDetails details) {
    Organization owner = incident.getOwnerOrganization();
    List<IncidentAffected.Party> parties = new ArrayList<>();
    for (String reference : details.affected()) {
      String[] slugs = reference.split("/", 2);
      Organization organization = organizations.get(slugs[0]);
      Project project =
          slugs.length < 2 ? null : organizations.getProject(organization.getSlug(), slugs[1]);
      boolean own = organization.getId().equals(owner.getId());
      boolean main =
          project != null
              && incident.getProject() != null
              && project.getId().equals(incident.getProject().getId());
      if (!(own && project == null) && !main) {
        parties.add(new IncidentAffected.Party(organization, project));
      }
    }
    return parties;
  }

  private Project project(IncidentGroup group, IncidentDetails details) {
    String slug = Slugs.normalize(details.projectSlug());
    return slug == null ? null : organizations.getProject(group.getOrganization().getSlug(), slug);
  }

  private List<Category> categories(IncidentDetails details) {
    Set<String> slugs =
        details.categorySlugs().stream().map(Slugs::normalize).collect(Collectors.toSet());
    slugs.remove(null);
    if (slugs.isEmpty()) {
      return List.of();
    }
    List<Category> found = categories.findBySlugIn(slugs);
    if (found.size() != slugs.size()) {
      Set<String> missing = new HashSet<>(slugs);
      found.forEach(c -> missing.remove(c.getSlug()));
      throw new ResourceNotFoundException("Nie ma kategorii: " + String.join(", ", missing) + ".");
    }
    return found;
  }
}
