package pl.koder95.incydentariusz.taxonomy;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Kategoria ze słownika incydentów; kategorie tworzą drzewo przez {@link #getParent()}. */
@Entity
@Table(name = "category")
public class Category {

  @Id private Long id;

  @Column(nullable = false, length = 40)
  private String slug;

  @Column(nullable = false, length = 100)
  private String name;

  @Column private String description;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "parent_id")
  private Category parent;

  protected Category() {}

  public Long getId() {
    return id;
  }

  public String getSlug() {
    return slug;
  }

  public String getName() {
    return name;
  }

  public String getDescription() {
    return description;
  }

  public Category getParent() {
    return parent;
  }
}
