# Instrukcje dla agentów

Zanim zaczniesz, przeczytaj [docs/WYMAGANIA.md](docs/WYMAGANIA.md): co serwis ma robić, reguły domeny i stan kamieni milowych. Uruchamianie i konfigurację opisuje [README.md](README.md).

## Język

- Interfejs, komunikaty błędów, JavaDoc, komentarze, opisy commitów i PR: **po polsku**, w języku neutralnym płciowo.
- Nazwy w kodzie (klasy, metody, zmienne): po angielsku.

## Build i testy

```bash
./mvnw spotless:apply    # formatowanie przed commitem (google-java-format)
./mvnw -B verify         # pełny build z testami; *IT wymagają Dockera
```

- Wymagany JDK 21 (`JAVA_HOME`). Node instaluje Maven, osobno go nie instaluj.
- Testy `*IT` są pomijane bez Dockera. Wynik „Skipped” nie oznacza, że przeszły: przed oddaniem pracy uruchom je z działającym Dockerem.
- Uruchomiona aplikacja blokuje `incydentariusz-starter/target/incydentariusz.jar`, więc zatrzymaj ją przed `install`.

## Reguły, których nie wolno złamać

1. **Granice modułów.** `incydentariusz-core` (`pl.koder95:incydentariusz`) to tylko logika i nie zależy od web ani startera.
2. **Liquibase.** Nie edytuj changesetów, które już istnieją na `main` lub w bazach deweloperskich. Każda zmiana schematu to nowy plik `changes/NNN-nazwa.yaml`.
3. **Uprawnienia** sprawdzaj przez `AccessPolicy`. Cudzy szkic daje 404, brak uprawnień do istniejącego zasobu daje 403.
4. **Ukryte szczegóły (R-INC-8)** usuwaj z danych przed szablonem, API, kanałem i powiadomieniem. Ukrycie w samym HTML nie wystarcza.
5. **Bezpieczeństwo.**
   - Bez skryptów inline (CSP).
   - Treść użytkownika tylko escapowana albo sanityzowana.
   - Sekrety tylko w zmiennych środowiskowych; nigdy nie commituj `.env`.
6. **Stałe domeny:**
   - adres właściciela `kontakt@koder95.pl`;
   - slugi ACME i KDR;
   - format `INC-AAA-BBB-YYYY-NNNN`;
   - numery `INF-0001`–`INF-0010` dla KDR.

   Zmienia je tylko właściciel projektu.
7. **Każda nowa reguła dostępu** ma test przypadku dozwolonego i zabronionego.

## Git

- Pracuj na gałęzi `feature/etap-N-krotki-opis` (lub `fix/…`), nigdy bezpośrednio na `main`.
- Commity są podpisywane (GPG). Nie wyłączaj podpisu i nie omijaj hooków.
- PR-y scala właściciel projektu.

## Utrzymanie dokumentacji

- Zmiana zachowania serwisu wymaga aktualizacji wymagania w `docs/WYMAGANIA.md` (stan ✅/🟡/⬜ i treść) w tym samym PR.
- Nowa zmienna środowiskowa trafia do tabeli w README i do `compose.yaml`.
