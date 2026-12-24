package pl.koder95.incydentariusz.web;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import pl.koder95.incydentariusz.incident.LeakedData;
import pl.koder95.incydentariusz.incident.Severity;

/** Dane formularza zgłoszenia i edycji incydentu, w postaci przesyłanej przez przeglądarkę. */
public class IncidentForm {

  /** Organizacja i grupa jako {@code org/grupa}; tylko przy zgłoszeniu. */
  private String target;

  /** Numer odrzuconego zgłoszenia do innej instancji, które ten formularz poprawia. */
  private UUID request;

  private String title;
  private String summary;
  private String description;
  private String impact;
  private String rootCause;
  private String recommendations;
  private Severity severity = Severity.MEDIUM;
  private String project;

  @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
  private LocalDate detectedOn;

  /** Puste, gdy znany jest tylko dzień. */
  @DateTimeFormat(iso = DateTimeFormat.ISO.TIME)
  private LocalTime detectedTime;

  @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
  private LocalDate occurredOn;

  @DateTimeFormat(iso = DateTimeFormat.ISO.TIME)
  private LocalTime occurredTime;

  private List<String> categories = new ArrayList<>();

  /** Rodzaje danych, których dotyczy wyciek. */
  private List<LeakedData> leakedData = new ArrayList<>();

  private String leakedDataNote;

  /** Dodatkowe podmioty: {@code organizacja} albo {@code organizacja/projekt} (slugi). */
  private List<String> affected = new ArrayList<>();

  /** Szczegóły widoczne tylko dla członków organizacji. */
  private boolean hideDetails;

  /** Slug organizacji z pola {@link #getTarget()} albo {@code null}. */
  String targetOrganization() {
    return target == null || !target.contains("/")
        ? null
        : target.substring(0, target.indexOf('/'));
  }

  /** Slug grupy z pola {@link #getTarget()} albo {@code null}. */
  String targetGroup() {
    return target == null || !target.contains("/")
        ? null
        : target.substring(target.indexOf('/') + 1);
  }

  public UUID getRequest() {
    return request;
  }

  public void setRequest(UUID request) {
    this.request = request;
  }

  public String getTarget() {
    return target;
  }

  public void setTarget(String target) {
    this.target = target;
  }

  public String getTitle() {
    return title;
  }

  public void setTitle(String title) {
    this.title = title;
  }

  public String getSummary() {
    return summary;
  }

  public void setSummary(String summary) {
    this.summary = summary;
  }

  public String getDescription() {
    return description;
  }

  public void setDescription(String description) {
    this.description = description;
  }

  public String getImpact() {
    return impact;
  }

  public void setImpact(String impact) {
    this.impact = impact;
  }

  public String getRootCause() {
    return rootCause;
  }

  public void setRootCause(String rootCause) {
    this.rootCause = rootCause;
  }

  public String getRecommendations() {
    return recommendations;
  }

  public void setRecommendations(String recommendations) {
    this.recommendations = recommendations;
  }

  public Severity getSeverity() {
    return severity;
  }

  public void setSeverity(Severity severity) {
    this.severity = severity;
  }

  public String getProject() {
    return project;
  }

  public void setProject(String project) {
    this.project = project;
  }

  public LocalDate getDetectedOn() {
    return detectedOn;
  }

  public void setDetectedOn(LocalDate detectedOn) {
    this.detectedOn = detectedOn;
  }

  public LocalTime getDetectedTime() {
    return detectedTime;
  }

  public void setDetectedTime(LocalTime detectedTime) {
    this.detectedTime = detectedTime;
  }

  public LocalDate getOccurredOn() {
    return occurredOn;
  }

  public void setOccurredOn(LocalDate occurredOn) {
    this.occurredOn = occurredOn;
  }

  public LocalTime getOccurredTime() {
    return occurredTime;
  }

  public void setOccurredTime(LocalTime occurredTime) {
    this.occurredTime = occurredTime;
  }

  public List<String> getCategories() {
    return categories;
  }

  public void setCategories(List<String> categories) {
    this.categories = categories == null ? new ArrayList<>() : categories;
  }

  public List<LeakedData> getLeakedData() {
    return leakedData;
  }

  public void setLeakedData(List<LeakedData> leakedData) {
    this.leakedData = leakedData == null ? new ArrayList<>() : leakedData;
  }

  public String getLeakedDataNote() {
    return leakedDataNote;
  }

  public void setLeakedDataNote(String leakedDataNote) {
    this.leakedDataNote = leakedDataNote;
  }

  public List<String> getAffected() {
    return affected;
  }

  public void setAffected(List<String> affected) {
    this.affected = affected == null ? new ArrayList<>() : affected;
  }

  public boolean isHideDetails() {
    return hideDetails;
  }

  public void setHideDetails(boolean hideDetails) {
    this.hideDetails = hideDetails;
  }
}
