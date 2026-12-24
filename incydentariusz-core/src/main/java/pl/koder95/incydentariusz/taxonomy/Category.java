package pl.koder95.incydentariusz.taxonomy;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Kategoria ze słownika incydentów; kategorie tworzą drzewo przez {@link #getParent()}. */
@Entity
@Table(name = "category")
public class Category {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, length = 40)
  private String slug;

  @Column(nullable = false, length = 100)
  private String name;

  @Column private String description;

  @Column(name = "data_leak", nullable = false)
  private boolean dataLeak;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "parent_id")
  private Category parent;

  protected Category() {}

  Category(String slug) {
    this.slug = slug;
  }

  void describe(String name, String description, Category parent, boolean dataLeak) {
    this.name = name;
    this.description = description;
    this.parent = parent;
    this.dataLeak = dataLeak;
  }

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

  /** Czy przy tej kategorii wskazuje się rodzaj danych, które wyciekły (R-INC-13). */
  public boolean isDataLeak() {
    return dataLeak;
  }

  public Category getParent() {
    return parent;
  }
}
