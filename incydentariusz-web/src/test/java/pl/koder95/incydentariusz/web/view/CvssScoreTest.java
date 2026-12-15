package pl.koder95.incydentariusz.web.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import pl.koder95.incydentariusz.vulnerability.RemediationStatus;
import pl.koder95.incydentariusz.web.view.Views.CvssScore;
import pl.koder95.incydentariusz.web.view.Views.VulnerabilityLink;

class CvssScoreTest {

  @Test
  void picksHighestScoreAmongLinkedCves() {
    CvssScore score =
        CvssScore.highest(
            List.of(
                link("CVE-2024-0001", "CVE", "7.5"),
                link("CVE-2021-44228", "CVE", "10.0"),
                link("CVE-2023-1234", "CVE", "9,8")));
    assertThat(score).isEqualTo(new CvssScore("10.0", "CVE-2021-44228", "/cve/CVE-2021-44228"));
  }

  @Test
  void ignoresCwesAndMissingScores() {
    assertThat(
            CvssScore.highest(
                List.of(
                    link("CWE-502", "CWE", "9.9"),
                    link("CVE-2024-0002", "CVE", null),
                    link("CVE-2024-0003", "CVE", "brak"))))
        .isNull();
    assertThat(CvssScore.highest(List.of())).isNull();
  }

  private static VulnerabilityLink link(String id, String kind, String cvss) {
    return new VulnerabilityLink(
        id, kind, id, cvss, Chip.of(RemediationStatus.CONFIRMED), null, null, null);
  }
}
