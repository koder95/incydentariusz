# Incydentariusz

Serwis do publikowania, dokumentowania i diagnozowania incydentów bezpieczeństwa — na wzór baz podatności (CVE/CWE). Incydenty mają identyfikatory `INC-AAA-BBB-YYYY-NNNN`, oś czasu, IoC, podpięte CVE/CWE z raportami naprawczymi, a subskrybenci dostają powiadomienia o wybranych organizacjach, projektach i grupach incydentów.

**Stos:** Spring Boot 4 · Mustache · PostgreSQL 17 · Liquibase · Tailwind CSS v4 · Docker

Instrukcje: [dla centrali](docs/INSTRUKCJA-CENTRALI.md) · [dla informatora](docs/INSTRUKCJA-INFORMATORA.md) · [dla programistów](docs/INSTRUKCJA-PROGRAMISTY.md)

Wymagania i reguły domeny: [docs/WYMAGANIA.md](docs/WYMAGANIA.md) · zasady pracy w repozytorium (także dla agentów AI): [AGENTS.md](AGENTS.md)

## Moduły

| Katalog | Artefakt Maven | Zawartość |
|---|---|---|
| `incydentariusz-core` | `pl.koder95:incydentariusz` | wyłącznie logika: model, persystencja, migracje Liquibase, serwisy |
| `incydentariusz-web` | `pl.koder95:incydentariusz-web` | kontrolery, szablony Mustache, Tailwind, Spring Security |
| `incydentariusz-starter` | `pl.koder95:incydentariusz-starter` | uruchamialna aplikacja Spring Boot |


Moduł logiki nie może zależeć od web ani startera — pilnuje tego `maven-enforcer-plugin` i test ArchUnit.

## Wymagania

- JDK 21 (`JAVA_HOME` musi wskazywać JDK 21)
- Docker (baza danych, testy integracyjne na Testcontainers)
- Node **nie** jest wymagany — Maven instaluje go lokalnie do `incydentariusz-web/target/`

## Uruchomienie

Całość w Dockerze:

```bash
docker compose up --build
```

Aplikacja: http://localhost:8080 · health: http://localhost:8080/actuator/health · Mailpit: http://localhost:8025

Z IDE (profil `dev`):

```bash
docker compose up -d postgres mailpit
./mvnw -pl incydentariusz-starter -am spring-boot:run -Dspring-boot.run.profiles=dev
```

Logowanie lokalne (profil `dev`, także w Dockerze): `informator@incydentariusz.local`, hasło `informator-dev`.

Dane demonstracyjne (profil `dev`) zakładają też zespoły organizacji, wszystkie z hasłem `demo-haslo-dev`:

| Konto | Rola |
|---|---|
| `analityk@incydentariusz.local` | analityk w ACME (publikuje i zmienia status incydentów) |
| `zglaszajacy@incydentariusz.local` | zgłaszający w OR1 (tworzy i poprawia własne szkice) |
| `zarzadca@incydentariusz.local` | zarządca MEDX (grupy incydentów i skład zespołu) |

Nowe konta zakłada się na `/register`; link aktywacyjny trafia do Mailpit (http://localhost:8025).

Konto właściciela serwisu (`kontakt@koder95.pl`) loguje się hasłem i kluczem dostępu (WebAuthn: klucz sprzętowy, Windows Hello, Touch ID, telefon). Przy pierwszym logowaniu hasłem serwis prosi o dodanie klucza; od tej pory bez niego konto nie ma żadnych uprawnień. Klucze są związane z domeną z `INCYDENTARIUSZ_BASE_URL`, więc ten adres musi się zgadzać z adresem, pod którym otwierany jest serwis.

Zapasowy klucz dodaje się w menu konta → „Bezpieczeństwo”.

Pozostałe konta mogą włączyć kod z aplikacji uwierzytelniającej w menu konta → „Bezpieczeństwo”. Zapomniane hasło ustawia się linkiem z e-maila („Nie pamiętasz hasła?”).

## API i kanał Atom

Tylko do odczytu, bez logowania. Zawsze zwracają to, co widzi gość.

| Adres | Zawartość |
|---|---|
| `GET /api/v1/incidents` | lista: `items`, `page`, `size`, `totalItems`, `totalPages` |
| `GET /api/v1/incidents/{id}` | szczegóły incydentu z diagnozą i opublikowanym raportem naprawczym |
| `GET /feeds/incidents.atom` | 50 ostatnio zmienionych incydentów |

- Filtry listy i kanału: `q`, `severity`, `status`, `org`, `group`, `project`, `category`, `from`, `to` (`RRRR-MM-DD`), `ioc`. `group` i `project` wymagają `org`.
- Lista przyjmuje też `page` (od 0) i `size` (domyślnie 20, najwyżej 100).
- Niepoprawny filtr daje 400 z opisem w polu `detail`, a nieznany incydent i szkic 404.
- `summary` incydentu to zwykły tekst. `description`, `impact`, `rootCause`, `recommendations`, treść wpisów osi czasu i `summary` raportu to sanityzowany HTML.
- Daty są w UTC (ISO 8601). `detectedDateOnly: true` oznacza, że znany jest tylko dzień wykrycia; `detectedAt` wskazuje wtedy jego południe w strefie serwisu. Tak samo działa `dateOnly` przy wpisach osi czasu.

```bash
curl 'http://localhost:8080/api/v1/incidents?org=acme&severity=CRITICAL'
```

## Build i testy

```bash
./mvnw verify            # build, testy jednostkowe, testy *IT na Testcontainers
./mvnw spotless:apply    # formatowanie (google-java-format)
```

Testy `*IT` są pomijane, gdy Docker nie jest dostępny.

## Konfiguracja

| Zmienna | Domyślnie | Opis |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/incydentariusz` | adres bazy |
| `DB_USER` / `DB_PASSWORD` | `incydentariusz` / — | dane dostępowe do bazy |
| `MAIL_HOST` / `MAIL_PORT` | `localhost` / `1025` | serwer SMTP |
| `MAIL_USER` / `MAIL_PASSWORD` | — | dane logowania do serwera SMTP (hasło to sekret) |
| `INCYDENTARIUSZ_MODE` | `INFORMANT` | tryb instancji: `CENTRAL` (centralny rejestr, wymaga [kluczy](#klucze-centrali)) albo `INFORMANT`; administrator centrali rozstrzyga o powiązaniach incydentów z organizacjami |
| `INCYDENTARIUSZ_CENTRAL_KEY` | — | prywatny klucz roboczy centrali (sekret), tylko w trybie `CENTRAL` |
| `INCYDENTARIUSZ_CENTRAL_AUTHORIZATION` | — | upoważnienie klucza roboczego podpisane kluczem głównym, tylko w trybie `CENTRAL` |
| `INCYDENTARIUSZ_CENTRAL_URL` | `https://incydenty.koder95.pl` | adres centrali (HTTPS), tylko u [informatora](#rejestracja-informatora) |
| `INCYDENTARIUSZ_INFORMANT_TOKEN` | — | token `inf_…` od centrali (sekret), tylko u informatora |
| `INCYDENTARIUSZ_SYNC_INTERVAL` | `PT1M` | przerwa między synchronizacjami z centralą |
| `INCYDENTARIUSZ_SHARE_HIDDEN_DETAILS` | `false` | czy wysyłać centrali ukryte szczegóły (odradzane) |
| `INCYDENTARIUSZ_SHARE_ATTACHMENTS` | `false` | czy informować centralę, że incydent ma załączniki |
| `INCYDENTARIUSZ_MAIN_INFORMANT_EMAIL` | — | e-mail głównego informatora; przy starcie powstaje dla niego konto administratora tej instancji|
| `INCYDENTARIUSZ_ADMIN_PASSWORD` | — | hasło administratora (12 znaków do 72 bajtów): głównego informatora, a gdy go nie wskazano (centrala), właściciela serwisu `kontakt@koder95.pl`. Ustawiane przy każdym starcie; puste nie zmienia hasła |
| `INCYDENTARIUSZ_RESERVED_SLUGS` | `acme,kdr` | slugi organizacji zastrzeżone dla właściciela serwisu |
| `INCYDENTARIUSZ_SECRETS_KEY` | — | klucz (sekret, 32 bajty w Base64: `openssl rand -base64 32`), którym serwis szyfruje w bazie sekrety weryfikacji kodem; bez niego nie da się jej włączyć. Po zmianie klucza działają tylko kody zapasowe |
| `INCYDENTARIUSZ_BASE_URL` | `http://localhost:8080` | publiczny adres serwisu: linki aktywacyjne w e-mailach i domena kluczy dostępu (WebAuthn) |
| `INCYDENTARIUSZ_MAIL_FROM` | `Incydentariusz <no-reply@incydentariusz.local>` | nadawca wiadomości (aktywacja konta, powiadomienia) |
| `INCYDENTARIUSZ_MAIL_OUTBOX_INTERVAL` | `PT30S` | przerwa między przebiegami wysyłki kolejki e-maili (ISO-8601) |
| `INCYDENTARIUSZ_MAIL_DIGEST_CRON` | `0 0 7 * * *` | kiedy wysyłać dzienne podsumowania powiadomień (cron Springa, strefa serwisu) |
| `SPRING_PROFILES_ACTIVE` | — | `dev` lub `prod` |
| `INCYDENTARIUSZ_CATALOG_ONLINE` | `true` | czy pobierać CVE z NVD i katalog CWE z MITRE; `false` zostawia tylko lokalny katalog i wpisy ręczne |
| `INCYDENTARIUSZ_CATALOG_NVD_URL` | `https://services.nvd.nist.gov/rest/json/cves/2.0` | adres NVD CVE API 2.0 |
| `INCYDENTARIUSZ_CATALOG_NVD_API_KEY` | — | klucz API NVD (sekret); bez niego odświeżanie CVE robi przerwy, żeby zmieścić się w limicie zapytań |
| `INCYDENTARIUSZ_CATALOG_CWE_URL` | `https://cwe.mitre.org/data/xml/cwec_latest.xml.zip` | archiwum XML katalogu CWE od MITRE |
| `INCYDENTARIUSZ_LEGAL_OPERATOR` | — | kto prowadzi serwis: imię i nazwisko albo nazwa. **Wymagane**: bez tego i bez adresu e-mail zakładanie kont w produkcji jest wstrzymane |
| `INCYDENTARIUSZ_LEGAL_EMAIL` | — | adres do kontaktu, także w sprawie danych osobowych. **Wymagany** |
| `INCYDENTARIUSZ_LEGAL_ADDRESS` | — | adres korespondencyjny; osoba prywatna może go nie podawać |
| `INCYDENTARIUSZ_LEGAL_NIP` | — | numer NIP |
| `INCYDENTARIUSZ_LEGAL_REGISTRY` | — | numer w rejestrze, np. `KRS 0000000000` |
| `INCYDENTARIUSZ_LEGAL_DPO` | — | kontakt do inspektora ochrony danych, jeśli go wyznaczono |
| `INCYDENTARIUSZ_LEGAL_HOSTING` | — | dostawca serwera (polityka prywatności) |
| `INCYDENTARIUSZ_LEGAL_MAIL_PROVIDER` | — | dostawca poczty (polityka prywatności) |
| `INCYDENTARIUSZ_LEGAL_TRANSFERS` | — | opis przekazywania danych poza EOG; puste oznacza w polityce, że do niego nie dochodzi |
| `INCYDENTARIUSZ_LEGAL_BACKUP_DAYS` | `30` | po ilu dniach najpóźniej wygasają kopie zapasowe |
| `INCYDENTARIUSZ_LEGAL_DIR` | — | katalog z własnymi tekstami `privacy.md`, `terms.md`, `contact.md`, `accessibility.md`; brakujący plik zastępuje wzór |
| `INCYDENTARIUSZ_LEGAL_TERMS_VERSION` | — | wersja własnego regulaminu; po jej zmianie serwis prosi o ponowną akceptację |
| `INCYDENTARIUSZ_ATTACHMENTS_DIR` | `data/attachments` (w obrazie `/data/attachments`) | katalog na załączniki incydentów; bez prawa zapisu serwis nie startuje |

### Wolumen załączników

`compose.yaml` podpina wolumen `attachments` do `/data/attachments`. W innym środowisku podepnij własny, inaczej załączniki znikną razem z kontenerem. Katalog z hosta musi należeć do użytkownika `10001:10001` (`chown 10001:10001 katalog`).

W bazie są tylko dane załączników, więc kopię bazy i wolumenu rób razem. Raz na dobę serwis usuwa pliki starsze niż 24 godziny bez wpisu w bazie. Nie podpinaj więc jednego wolumenu do dwóch instancji.

## Rejestracja informatora

Oficjalna centrala ma adres <https://incydenty.koder95.pl>. Informatorów rejestruje jej administrator: strona organizacji prowadzącej instancję → „Informatorzy” → „Zarejestruj”. Token `inf_…` widać tylko raz. Potem aktywuj informatora i przypisz mu organizacje, które nie mają jeszcze incydentów w centrali.

W instancji informatora ustaw `INCYDENTARIUSZ_INFORMANT_TOKEN` (adres centrali jest wbudowany), a potem uruchom ją ponownie. Stan i kolejkę pokazuje „Administracja” → „Synchronizacja”.

- Slugi organizacji muszą być takie same w obu instancjach. Grupy i projekty centrala zakłada sama.
- Do centrali trafia tylko to, co widać publicznie. `INCYDENTARIUSZ_SHARE_HIDDEN_DETAILS=true` wysyła też ukryte szczegóły; **odradzamy to**, bo zobaczą je administratorzy centrali i członkowie organizacji w centrali.
- Połączenie zawsze rozpoczyna informator, więc nie musi być dostępny z internetu.
- Incydenty innych instancji są w zakładce „Incydenty” → „Inne instancje”. Pochodzą na bieżąco z centrali i nie są zapisywane w bazie.

## Klucze centrali

Informatorzy ufają tylko centrali, której klucz roboczy podpisał właściciel serwisu kluczem głównym. Bez ważnego klucza roboczego tryb `CENTRAL` nie startuje. Klucze tworzy narzędzie w pliku aplikacji. Uruchamia się je w terminalu na komputerze bez sieci, z Javą 21; nie potrzebuje bazy.

**1. Klucz główny (raz):**

```bash
mkdir klucze
java -jar incydentariusz.jar central-keys root ./klucze
```

- `root-private.key`: zaszyfrowany hasłem klucz prywatny. Zostaje poza siecią, z kopią zapasową. Kto zdobędzie plik i hasło, może podszyć się pod centralę, a po utracie klucza potrzebna jest nowa wersja aplikacji u wszystkich informatorów.
- `root-public.txt`: klucz publiczny. Jest wbudowany w aplikację (`CentralRootKey.EMBEDDED`); zmienia go tylko właściciel projektu, wydając nową wersję. Żadne ustawienie go nie podmienia.

**2. Klucz roboczy (przed końcem ważności, domyślnie co 90 dni):**

```bash
java -jar incydentariusz.jar central-keys issue ./klucze/root-private.key ./klucze 90
```

Powstaje `central-RRRR-MM-DD.env` z dwiema zmiennymi do środowiska serwera centrali. Po ich dodaniu uruchom centralę ponownie i usuń plik. Na 14 dni przed końcem ważności centrala codziennie ostrzega w dzienniku, a po terminie przestaje podpisywać.

**Unieważnienie:** gdy klucz roboczy wycieknie, wydaj nowy. Nowsze upoważnienie unieważnia wszystkie starsze u informatorów, którzy je zobaczyli; pozostałych chroni termin ważności, więc nie wydawaj kluczy na dłużej, niż trzeba. Data wydania pochodzi z zegara komputera, na którym działa narzędzie, więc musi być poprawna.

## Wydanie

1. Ustaw wersję bez `-SNAPSHOT`, np. `1.0.0-RC1`, we wszystkich czterech plikach `pom.xml` i scal zmianę do `main`.
2. Na tym commicie utwórz podpisany tag z `v` na początku: `git tag -s v1.0.0-RC1 -m "1.0.0-RC1" && git push origin v1.0.0-RC1`.

Tag uruchamia testy, publikuje obraz `ghcr.io/koder95/incydentariusz` dla amd64 i arm64 i tworzy wydanie na GitHubie (`.github/workflows/release.yml`). Wersja z myślnikiem jest wydaniem próbnym i nie zastępuje obrazu `latest`.

## Licencja

[Apache License 2.0](LICENSE). Copyright 2026 koder95.
