package pl.koder95.incydentariusz.web.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import pl.koder95.incydentariusz.web.view.Views.Pager;

class PagersTest {

  @Test
  void keepsFiltersAndEncodesTheirValues() {
    Map<String, String> filters = new LinkedHashMap<>();
    filters.put("q", "a&b {c} +1");
    filters.put("org", null);
    filters.put("status", "");
    Pager pager =
        Pagers.of(new PageImpl<>(List.of(1), PageRequest.of(1, 10), 30), "/incidents", filters);
    assertThat(pager.prevUrl()).isEqualTo("/incidents?q=a%26b%20%7Bc%7D%20%2B1");
    assertThat(pager.nextUrl()).isEqualTo("/incidents?q=a%26b%20%7Bc%7D%20%2B1&page=2");
    assertThat(pager.label()).isEqualTo("Strona 2 z 3");
  }

  @Test
  void singlePageHasNoPager() {
    assertThat(Pagers.of(new PageImpl<>(List.of(1)), "/incidents", Map.of())).isNull();
  }

  @Test
  void pageNumberIsClamped() {
    assertThat(Pagers.number(-5)).isZero();
    assertThat(Pagers.number(Integer.MAX_VALUE)).isLessThan(Integer.MAX_VALUE / 1000);
  }
}
