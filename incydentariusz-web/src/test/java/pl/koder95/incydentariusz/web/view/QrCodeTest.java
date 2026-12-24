package pl.koder95.incydentariusz.web.view;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.zxing.qrcode.decoder.Decoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class QrCodeTest {

  @Test
  void drawnModulesDecodeBackToText() throws Exception {
    String text = "otpauth://totp/Incydentariusz:osoba%40example.test?secret=GEZDGNBVGY3TQOJQ";
    String uri = QrCode.dataUri(text);
    assertThat(uri).startsWith("data:image/svg+xml;base64,");
    String svg =
        new String(
            Base64.getDecoder().decode(uri.substring(uri.indexOf(',') + 1)),
            StandardCharsets.UTF_8);

    Matcher size = Pattern.compile("viewBox=\"0 0 (\\d+)").matcher(svg);
    assertThat(size.find()).isTrue();
    int margin = 4;
    int modules = Integer.parseInt(size.group(1)) - 2 * margin;
    boolean[][] image = new boolean[modules][modules];
    Matcher module = Pattern.compile("M(\\d+) (\\d+)h1v1").matcher(svg);
    while (module.find()) {
      image[Integer.parseInt(module.group(2)) - margin][
              Integer.parseInt(module.group(1)) - margin] =
          true;
    }
    assertThat(new Decoder().decode(image).getText()).isEqualTo(text);
  }
}
