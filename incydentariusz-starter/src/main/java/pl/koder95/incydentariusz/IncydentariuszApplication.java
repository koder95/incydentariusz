package pl.koder95.incydentariusz;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Punkt wejścia aplikacji. Leży w pakiecie bazowym, więc skanowanie komponentów, encji i
 * repozytoriów obejmuje zarówno logikę ({@code incydentariusz}), jak i warstwę web.
 */
@SpringBootApplication
public class IncydentariuszApplication {

  public static void main(String[] args) {
    SpringApplication.run(IncydentariuszApplication.class, args);
  }
}
