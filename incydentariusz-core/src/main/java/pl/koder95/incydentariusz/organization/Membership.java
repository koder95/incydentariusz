package pl.koder95.incydentariusz.organization;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import pl.koder95.incydentariusz.user.AppUser;

/** Członkostwo konta w organizacji z rolą. */
@Entity
@Table(name = "organization_member")
public class Membership {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "organization_id", nullable = false, updatable = false)
  private Organization organization;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "user_id", nullable = false, updatable = false)
  private AppUser user;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private MemberRole role;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  protected Membership() {}

  Membership(Organization organization, AppUser user, MemberRole role, Instant createdAt) {
    this.organization = Objects.requireNonNull(organization);
    this.user = Objects.requireNonNull(user);
    this.role = Objects.requireNonNull(role);
    this.createdAt = Objects.requireNonNull(createdAt);
  }

  void changeRole(MemberRole role) {
    this.role = Objects.requireNonNull(role);
  }

  public Long getId() {
    return id;
  }

  public Organization getOrganization() {
    return organization;
  }

  public AppUser getUser() {
    return user;
  }

  public MemberRole getRole() {
    return role;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
