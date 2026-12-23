package pl.koder95.incydentariusz.web.mock;

import java.util.List;
import org.springframework.stereotype.Component;
import pl.koder95.incydentariusz.web.view.Views.SyncQueueItem;
import pl.koder95.incydentariusz.web.view.Views.SyncState;

/** Przykładowy stan synchronizacji. Zastąpi go prawdziwy, gdy powstanie wymiana danych (KM 8). */
@Component
public class MockData {

  public SyncState syncState() {
    return new SyncState(
        "INFORMANT",
        "INF-0193",
        "https://rejestr.example",
        true,
        "2 min temu",
        "2 min temu",
        18_452,
        2,
        null,
        List.of(
            new SyncQueueItem("Incydent", "INC-OR1-OPS-2026-0003 (rew. 3)", "Oczekuje", 0, null),
            new SyncQueueItem(
                "Raport naprawczy",
                "INC-MEDX-HIS-2026-0012",
                "Ponowienie",
                2,
                "HTTP 503 z centrali")));
  }
}
