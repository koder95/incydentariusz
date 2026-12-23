package pl.koder95.incydentariusz;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import pl.koder95.incydentariusz.federation.CentralKeyTool;

/**
 * Punkt wejścia aplikacji. Leży w pakiecie bazowym, więc skanowanie komponentów, encji i
 * repozytoriów obejmuje zarówno logikę ({@code incydentariusz}), jak i warstwę web.
 */
@SpringBootApplication
public class IncydentariuszApplication {

  public static void main(String[] args) {
    // Narzędzie do kluczy działa bez sieci i bazy, więc nie uruchamia serwisu.
    if (args.length > 0 && CentralKeyTool.COMMAND.equals(args[0])) {
      System.exit(CentralKeyTool.main(args));
    }
    SpringApplication.run(IncydentariuszApplication.class, args);
  }
}
