package pl.koder95.incydentariusz.incident;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.Arrays;
import java.util.Collection;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Zbiór rodzajów danych jako nazwy po przecinku. Kolumna incydentu zamiast osobnej tabeli, bo tych
 * wartości się nie wyszukuje, a zmianę incydentu i tak wykrywa wyzwalacz.
 */
@Converter
class LeakedDataConverter implements AttributeConverter<Set<LeakedData>, String> {

  @Override
  public String convertToDatabaseColumn(Set<LeakedData> kinds) {
    return kinds == null ? "" : text(kinds);
  }

  @Override
  public Set<LeakedData> convertToEntityAttribute(String text) {
    return text == null || text.isEmpty()
        ? Set.of()
        : Arrays.stream(text.split(","))
            .map(LeakedData::valueOf)
            .collect(Collectors.toCollection(TreeSet::new));
  }

  private static String text(Collection<LeakedData> kinds) {
    return kinds.stream().sorted().map(Enum::name).collect(Collectors.joining(","));
  }
}
