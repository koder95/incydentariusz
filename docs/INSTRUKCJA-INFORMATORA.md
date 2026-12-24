# Instrukcja dla informatora

Dla osoby, która wdraża i prowadzi instancję informatora, oraz dla zespołów, które obsługują w niej incydenty. Prowadzenie centrali opisuje [osobna instrukcja](INSTRUKCJA-CENTRALI.md), a własne programy [instrukcja dla programistów](INSTRUKCJA-PROGRAMISTY.md).

**Skrót:** sekcje 1–5 są dla administracji instancji, a 6–9 dla zespołów organizacji.

## Czym jest informator

Informator to własna instancja Incydentariusza. Prowadzi incydenty swoich organizacji, nadaje im numery i przekazuje je do centrali, czyli wspólnego rejestru pod adresem <https://incydenty.koder95.pl>.

- **Połączenie zawsze rozpoczyna informator.** Instancja nie musi być dostępna z internetu i może działać tylko w sieci lokalnej.
- **Do centrali trafia tylko to, co widać publicznie.** Szkice, ukryte szczegóły, pliki, zadania, zależności projektów i nazwiska autorów zostają u Ciebie.
- **Cudze incydenty nie są zapisywane w Twojej bazie.** Serwis pobiera je z centrali w chwili wyświetlania.
- **Bez centrali też działa.** Możesz zacząć od pracy samodzielnej i połączyć się później.

## 1. Wdrożenie

Potrzebujesz serwera z Dockerem i Docker Compose oraz Gita. Zbuduj obraz:

```bash
git clone https://github.com/koder95/incydentariusz.git
docker build -t incydentariusz:local incydentariusz
mkdir wdrozenie && cd wdrozenie
```

Od wersji 1.0 budowanie nie jest potrzebne: użyj w `compose.yaml` obrazu `ghcr.io/koder95/incydentariusz:1.0.0` zamiast `incydentariusz:local`.

W katalogu `wdrozenie` utwórz trzy pliki. Plik `compose.yaml` z repozytorium służy tylko do pracy lokalnej: ma jawne hasła i dane demonstracyjne.

**`compose.yaml`**

```yaml
services:
  postgres:
    image: postgres:17-alpine
    restart: unless-stopped
    environment:
      POSTGRES_DB: incydentariusz
      POSTGRES_USER: incydentariusz
      POSTGRES_PASSWORD: ${DB_PASSWORD:?ustaw DB_PASSWORD w pliku .env}
    volumes:
      - pgdata:/var/lib/postgresql/data
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U incydentariusz -d incydentariusz"]
      interval: 5s
      retries: 10

  app:
    image: incydentariusz:local
    restart: unless-stopped
    depends_on:
      postgres:
        condition: service_healthy
    env_file: .env
    volumes:
      - attachments:/data/attachments

  caddy:
    image: caddy:2
    restart: unless-stopped
    depends_on: [app]
    ports: ["80:80", "443:443"]
    volumes:
      - ./Caddyfile:/etc/caddy/Caddyfile:ro
      - caddy:/data

volumes:
  pgdata:
  attachments:
  caddy:
```

**`Caddyfile`** (Caddy sam uzyska certyfikat HTTPS, gdy domena wskazuje na ten serwer, a porty 80 i 443 są otwarte)

```
incydenty.example.org {
	reverse_proxy app:8080
}
```

W sieci lokalnej dopisz pod pierwszą linią `tls internal`. Caddy użyje wtedy własnego certyfikatu, a przeglądarki trzeba nauczyć mu ufać. Samo HTTP nie wystarczy, bo logowanie działa tylko przez HTTPS.

**`.env`**

```bash
INCYDENTARIUSZ_MODE=INFORMANT
INCYDENTARIUSZ_BASE_URL=https://incydenty.example.org

# Konto administratora tej instancji
INCYDENTARIUSZ_MAIN_INFORMANT_EMAIL=administracja@example.org
# Od 12 znaków; po pierwszym logowaniu usuń tę linię
INCYDENTARIUSZ_ADMIN_PASSWORD=

# Token od centrali; do czasu rejestracji zostaw pusty
INCYDENTARIUSZ_INFORMANT_TOKEN=

# Szyfruje sekrety weryfikacji kodem; utwórz raz: openssl rand -base64 32
INCYDENTARIUSZ_SECRETS_KEY=

# Kto prowadzi serwis: widać to w stopce i dokumentach. Bez tych danych nikt nie założy konta
INCYDENTARIUSZ_LEGAL_OPERATOR=
INCYDENTARIUSZ_LEGAL_EMAIL=
INCYDENTARIUSZ_LEGAL_HOSTING=
INCYDENTARIUSZ_LEGAL_MAIL_PROVIDER=

DB_URL=jdbc:postgresql://postgres:5432/incydentariusz
DB_USER=incydentariusz
DB_PASSWORD=

INCYDENTARIUSZ_MAIL_FROM=Incydentariusz <incydenty@example.org>
MAIL_HOST=smtp.example.org
MAIL_PORT=587
MAIL_USER=incydenty@example.org
MAIL_PASSWORD=haslo-do-poczty
SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_ENABLE=true
```

Hasła utwórz poleceniem `openssl rand -hex 24`. Klucza `INCYDENTARIUSZ_SECRETS_KEY` potem nie zmieniaj: kody z aplikacji przestałyby działać i zostałyby tylko kody zapasowe. Wartości ze znakiem `$` ujmij w pojedyncze cudzysłowy. Plik zawiera sekrety: ogranicz do niego dostęp (`chmod 600 .env`) i nie dodawaj go do repozytorium.

Port 587 wymaga zwykle `STARTTLS`, jak w przykładzie. Dla portu 465 zastąp tę linię przez `SPRING_MAIL_PROPERTIES_MAIL_SMTP_SSL_ENABLE=true`. Pozostałe zmienne opisuje [README](../README.md#konfiguracja).

Uruchom serwis:

```bash
docker compose up -d
docker compose logs -f app
```

Tabele w bazie powstają same przy pierwszym starcie. Stan serwisu podaje `/actuator/health` (oczekiwany wynik: `UP`).

Serwer musi mieć wyjście do serwera poczty, do centrali (`incydenty.koder95.pl`, port 443) oraz do `services.nvd.nist.gov` i `cwe.mitre.org` (katalogi CVE i CWE). Bez katalogów w sieci ustaw `INCYDENTARIUSZ_CATALOG_ONLINE=false`; ogólne słabości CWE są w bazie od początku.

Po pierwszym logowaniu usuń `INCYDENTARIUSZ_ADMIN_PASSWORD` z `.env` i wykonaj `docker compose up -d`. Hasło zostaje w bazie jako skrót.

W każdej instancji powstaje też konto właściciela serwisu `kontakt@koder95.pl`. U informatora nie ma ono hasła, więc nie da się na nie zalogować.

Zanim pokażesz serwis innym, przejdź listę z [wymogów prawnych](PRAWO.md#zanim-uruchomisz-serwis): dane operatora, umowy z dostawcami, sprawdzenie regulaminu i polityki prywatności.

## 2. Organizacje i zespoły

1. **Załóż organizację:** „Organizacje” → „Załóż organizację”. Slug (2–16 liter lub cyfr) wchodzi do numerów incydentów i nie da się go zmienić. **Musi być taki sam jak w centrali**, więc uzgodnij go przed dodaniem pierwszego incydentu.
2. **Dodaj grupy:** zakładka „Grupy incydentów” → „Nowa grupa”. Grupa to drugi człon numeru, np. `WEB` w `INC-FIRMA-WEB-2026-0001`. Grupę `INF`, na incydenty samej instancji, tworzy administrator przyciskiem „Utwórz grupę INF”.
3. **Dodaj projekty** na stronie organizacji, jeśli incydenty dotyczą konkretnych systemów.
4. **Zbierz zespół:** każda osoba zakłada konto na `/register` i potwierdza je linkiem z e-maila. Potem w zakładce „Zespół” dodajesz ją po adresie e-mail i wybierasz rolę.

| Rola | Co może |
|---|---|
| Zgłaszający | widzi szkice i ukryte szczegóły, tworzy i poprawia własne szkice |
| Analityk | także poprawia i publikuje incydenty, zmienia status, prowadzi CVE/CWE i raporty |
| Zarządca | także prowadzi grupy, projekty, zadania i zespół, odpowiada na wskazania innych organizacji |

Organizację może założyć każde potwierdzone konto i zostaje jej zarządcą. Administrator ma pełny dostęp do wszystkich.

## 3. Połączenie z centralą

1. **Przekaż administracji centrali:** nazwę i adres HTTPS instancji oraz slugi organizacji, których incydenty prowadzisz. Organizacja nie może mieć jeszcze incydentów w centrali.
2. **Odbierz token** `inf_…`. Centrala pokazuje go tylko raz, więc poproś o bezpieczny kanał.
3. Wpisz go w `.env` jako `INCYDENTARIUSZ_INFORMANT_TOKEN` i wykonaj `docker compose up -d`. Adres centrali jest wbudowany.
4. Otwórz „Administracja” → „Synchronizacja” i wybierz **„Synchronizuj teraz”**. Po odświeżeniu strony zobaczysz swój numer `INF-NNNN` i datę udanego połączenia.

Od tej pory serwis łączy się sam co minutę. Wysyła też incydenty opublikowane wcześniej, a po każdej zmianie nową wersję. Incydenty organizacji, której centrala Ci nie przypisała, czekają w kolejce. Grupy i projekty centrala zakłada sama.

### Co udostępniasz centrali

| Zmienna | Domyślnie | Skutek włączenia |
|---|---|---|
| `INCYDENTARIUSZ_SHARE_HIDDEN_DETAILS` | `false` | Centrala dostaje ukryte szczegóły. **Odradzamy:** zobaczą je administratorzy centrali i członkowie organizacji w centrali |
| `INCYDENTARIUSZ_SHARE_ATTACHMENTS` | `false` | Centrala dowiaduje się, że incydent ma co najmniej jeden załącznik, i pokazuje zespołowi przycisk do panelu w Twojej instancji. Pliki, ich nazwy i liczba zostają u Ciebie |

Gdy zespół ukryje szczegóły już wysłanego incydentu, centrala usunie je u siebie przy najbliższej synchronizacji.

## 4. Co przychodzi z centrali

- **Zgłoszenia.** Członek organizacji może zgłosić jej incydent w centrali. U Ciebie powstaje szkic z numerem i oznaczeniem „Zgłoszono w centrali”. Sprawdź go, uzupełnij i opublikuj. Centrala nie podaje, kto złożył zgłoszenie.
- **Decyzje o powiązaniach.** Gdy incydent wskazuje inną organizację, centrala może to powiązanie potwierdzić, ukryć albo zerwać. Serwis stosuje te decyzje sam.
- **Incydenty innych instancji.** Są w „Incydenty” → „Inne instancje”, tylko do odczytu. Zapytanie wpisane w wyszukiwarkę trafia do centrali.

## 5. Panel administracji

Otwiera go menu konta → „Moderacja”.

- **Moderacja:** szkice czekające na publikację oraz włączanie i wyłączanie kont.
- **Zgłoszenia treści:** każdy może zgłosić stronę, która łamie prawo albo regulamin. Rozpatrz zgłoszenie z uzasadnieniem. Zasady i terminy: [PRAWO.md](PRAWO.md#codzienna-obsługa).
- **Blokada i usuwanie treści:** na stronie incydentu, w części „Moderacja”. Zablokowany incydent nie jest wysyłany do centrali, ale jej kopia zostaje: napisz do administracji centrali.
- **Synchronizacja:** stan połączenia, ostatni błąd i kolejka.
- **Zastrzeżone slugi:** nazwy, których nikt inny nie może użyć. Slugi `acme` i `kdr` należą do właściciela serwisu.
- **Kategorie:** słownik tej instancji. Centrala rozpoznaje kategorie po slugu, a nieznanych nie pokazuje.

## 6. Obsługa incydentu

### Zgłoszenie

Menu konta → „Zgłoś incydent”. Powstaje **szkic**, który widzi tylko zespół.

- **Wykrycie** ma od razu bieżącą datę i godzinę. Jeśli godzina nie jest znana, wyczyść ją, a incydent pokaże samą datę.
- **Streszczenie** jest zawsze publiczne. Nie wpisuj w nim niczego poufnego.
- **Kategorie:** przy kategorii związanej z wyciekiem można wskazać rodzaj danych. Opisz rodzaj i skalę, nigdy same dane. Danych osób, których dotyczy incydent, nie podawaj w żadnym polu.
- **Widoczność:** ukrycie szczegółów zostawia publicznie tylko numer, tytuł, ważność, status, organizację, grupę, kategorie, daty i streszczenie.
- **Dodatkowe podmioty:** obca organizacja będzie widoczna publicznie dopiero po potwierdzeniu przez jej zarządcę.

### Statusy

| Status | Znaczenie |
|---|---|
| Szkic | widzi go tylko zespół; tylko szkic można usunąć |
| Opublikowany | publiczny; zespół określa teraz słabość (CWE) |
| W analizie | trwa ustalanie przyczyny |
| Złagodzony | skutki są opanowane |
| Rozwiązany | obsługa zakończona |
| Odrzucony | zgłoszenie okazało się niezasadne |

**Przed analizą wskaż słabość.** W zakładce „CVE / CWE” podepnij co najmniej jedno CWE, czyli prawdopodobną przyczynę incydentu. To szacunek: wystarczy ogólne, np. CWE-20, a analiza może go zmienić. Bez CWE incydent nie przejdzie do dalszych etapów. Można go tylko odrzucić.

### Diagnoza

- **Oś czasu:** wpisy są ułożone według dat, a pod datą według godzin. „Dodaj” wstawia bieżącą datę i godzinę, a „Dodaj wpis” przy istniejącej dacie wstawia tylko ją. Godzina jest opcjonalna; wpis bez niej jest na początku dnia.
- **IoC (wskaźniki kompromitacji):** ślady ataku, np. adres IP, domena albo skrót pliku. Pozwalają sprawdzić, czy ten sam atak dotknął inne systemy, i znaleźć powiązane incydenty.
- **Źródła:** odnośniki HTTPS, np. komunikat producenta.
- **Załączniki:** PDF, DOCX, XLSX, ODT, ODS, TXT i CSV, do 10 MB, bez makr i szyfrowania. Widzi je tylko zespół i administrator. Przycisk „Załączniki” prowadzi do panelu, w którym można je przeglądać i pobierać.

### Naprawa i raport

1. W zakładce „CVE / CWE” podepnij luki i prowadź ich stan: Podejrzewane → Potwierdzone → Usunięte, Ryzyko zaakceptowane albo Nie dotyczy. „Usunięte” wymaga wersji naprawczej albo notatki, a „Ryzyko zaakceptowane” uzasadnienia.
2. Zmień status incydentu na „Złagodzony” albo „Rozwiązany”.
3. W zakładce „Raport naprawczy” napisz podsumowanie i opublikuj raport. Żaden wpis nie może już mieć stanu „Podejrzewane”.

Do publikacji raportu bieżący stan luk widzą tylko analitycy i zarządcy. Potem wszyscy widzą stan z ostatniego opublikowanego raportu, chyba że szczegóły są ukryte.

**Incydent tutaj to nie zgłoszenie do urzędu.** Jeśli przepisy tego wymagają, zgłoś go osobno do właściwego CSIRT, a naruszenie ochrony danych do Prezesa UODO w 72 godziny.

## 7. Praca zespołu

- **Zadania:** zarządca tworzy w zakładce „Zadania” listę kroków, która pojawia się przy każdym niezakończonym incydencie, i przypisuje do niej osoby. Checklista jest wspólna: krok odhacza jedna z nich.
- **Akcje:** krok albo ukończenie zadania może zmieniać status incydentu lub publikować raport. Osoba odhaczająca musi mieć do tego uprawnienia, a skutek widać przed odhaczeniem.
- **Moje zadania:** w menu konta, wszystkie Twoje nieodhaczone kroki w jednym miejscu.
- **Wskazania:** gdy inna organizacja wskaże Twoją jako dotkniętą, zarządca potwierdza to albo odrzuca. Potwierdzenia uznanego przez centralę nie można wycofać, ale można wnioskować o ukrycie powiązania.
- **Zależności projektu:** na stronie projektu analitycy prowadzą listę bibliotek i ich luk. Poza analitykami, zarządcami i administratorem nikt jej nie widzi, także centrala.

## 8. Powiadomienia

Organizację, grupę albo projekt można subskrybować, a pojedynczy incydent obserwować. W menu konta → „Subskrypcje” ustawisz próg ważności i sposób powiadamiania: tylko w aplikacji, e-mailem od razu albo raz dziennie o 7:00. Zmian w incydentach innych instancji nie da się obserwować tutaj, tylko w centrali.

## 9. Bezpieczeństwo konta

W menu konta → „Bezpieczeństwo”:

- **Weryfikacja kodem:** po haśle podajesz też kod z aplikacji, np. Google Authenticator. Włącz ją co najmniej na kontach administratorów i zarządców. Potwierdź hasło, zeskanuj kod QR i przepisz kod.
- **Kody zapasowe:** zapisz je poza telefonem. Serwis pokazuje je tylko raz, a każdy działa raz.
- **Hasło:** zmienisz je linkiem wysłanym na adres konta. Zmiana kończy wszystkie sesje.

## 10. Utrzymanie

### Kopia zapasowa

Baza i załączniki tworzą całość, więc kopiuj je razem, przy zatrzymanej aplikacji:

```bash
docker compose stop app
docker compose exec -T postgres pg_dump -U incydentariusz -Fc incydentariusz > baza.dump
docker compose run --rm -T --no-deps --entrypoint tar app -C /data/attachments -cf - . > zalaczniki.tar
docker compose start app
```

Osobno, w bezpiecznym miejscu, przechowuj kopię pliku `.env`. Kopię bazy też chroń: są w niej ukryte szczegóły incydentów.

Odtworzenie zastępuje obecną zawartość bazy:

```bash
docker compose stop app
docker compose exec -T postgres pg_restore -U incydentariusz -d incydentariusz --clean --if-exists < baza.dump
docker compose run --rm -T --no-deps --entrypoint tar app -C /data/attachments -xf - < zalaczniki.tar
docker compose start app
```

**Po odtworzeniu starszej kopii** porównaj w centrali numery swoich najnowszych incydentów z tymi w bazie. Serwis nie pamięta numerów nadanych po wykonaniu kopii i mógłby nadać je ponownie innym incydentom. Jeśli jakichś brakuje, nie dodawaj nowych incydentów w tych grupach, dopóki nie wyjaśnisz tego z administracją centrali. Dlatego rób kopie często.

### Aktualizacja

Najpierw zrób kopię zapasową. Potem w katalogu `wdrozenie`:

```bash
git -C ../incydentariusz pull
docker build -t incydentariusz:local ../incydentariusz
docker compose up -d
```

Z gotowym obrazem zamiast dwóch pierwszych poleceń zmień jego wersję w `compose.yaml`. Baza aktualizuje się sama przy starcie. Powrót do starszej wersji wymaga odtworzenia kopii sprzed aktualizacji.

## 11. Problemy

Stan połączenia i treść błędu pokazuje „Administracja” → „Synchronizacja”, a więcej szczegółów `docker compose logs app`. Brak połączenia nie przeszkadza w pracy: zmiany czekają w kolejce i wyślą się same.

| Objaw | Co zrobić |
|---|---|
| „Aby włączyć synchronizację, ustaw INCYDENTARIUSZ_INFORMANT_TOKEN” | Wpisz token do `.env` i wykonaj `docker compose up -d` |
| „Centrala odrzuciła token” | Token zmieniono, unieważniono albo informator nie jest aktywny. Poproś administrację centrali o sprawdzenie |
| „Centrala nie odpowiada” | Sprawdź wyjście z serwera na port 443. Jeśli działa, poczekaj: serwis próbuje co minutę |
| „… bez podpisu oficjalnej centrali” | Odpowiada ktoś inny niż centrala, np. serwer pośredniczący w sieci. Sprawdź adres i sieć |
| „Odpowiedź centrali jest niezrozumiała” | Zaktualizuj aplikację |
| Incydent długo czeka na wysłanie | Przyczyna jest pod nim w kolejce. Bez niej zwykle czeka na przypisanie organizacji w centrali |
| Serwis nie startuje: „Nie można zapisywać załączników” | Wolumen musi należeć do użytkownika `10001:10001` |
| Logowanie kończy się błędem 403 | Otwórz serwis przez HTTPS, pod adresem z `INCYDENTARIUSZ_BASE_URL` |
| Nie dochodzą e-maile | Sprawdź zmienne `MAIL_…` i dziennik |

### Hasła i konta

- **Zapomniane hasło:** „Nie pamiętasz hasła?” na stronie logowania. Link przychodzi e-mailem i działa godzinę.
- **Utracony telefon i kody zapasowe:** w „Administracja” → „Moderacja” wybierz przy koncie „Wyłącz weryfikację kodem”. Najpierw upewnij się innym kanałem, że prosi właściwa osoba.
- **Administrator bez dostępu do poczty:** ustaw hasło przez `INCYDENTARIUSZ_ADMIN_PASSWORD` i uruchom serwis ponownie. Potem usuń tę linię, bo przy każdym starcie nadpisywałaby hasło zmienione w serwisie.
- **Administrator bez telefonu i kodów zapasowych**, gdy nie ma drugiego administratora:

  ```bash
  docker compose exec postgres psql -U incydentariusz -c "delete from user_totp where user_id = (select id from app_user where email = 'administracja@example.org')"
  ```
