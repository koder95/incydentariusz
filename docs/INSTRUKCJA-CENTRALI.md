# Instrukcja dla centrali

Dla osoby, która wdraża i prowadzi centralę Incydentariusza. Instancję, która łączy się z centralą, opisuje [instrukcja dla informatora](INSTRUKCJA-INFORMATORA.md).

## Czym jest centrala

Centrala to wspólny, publiczny rejestr incydentów. Zbiera incydenty od informatorów, czyli osobnych instancji serwisu, i może też prowadzić organizacje, które własnej instancji nie mają.

- **Połączenie zawsze rozpoczyna informator.** Centrala nigdy nie łączy się z jego instancją.
- **Centrala dostaje tylko dane publiczne.** Nie prosi o ukryte szczegóły i nie wie, że je pominięto.
- **Incydent od informatora jest tu tylko do odczytu.** Zmienia go zespół w tamtej instancji.
- **Oficjalna centrala jest jedna:** <https://incydenty.koder95.pl>. Informatorzy ufają podpisowi właściciela serwisu, a nie adresowi, więc centrali z innym kluczem nie da się im podstawić.

## 1. Klucze

Bez ważnego klucza roboczego centrala nie wystartuje. Klucze tworzy właściciel serwisu, na komputerze bez sieci, z Javą 21. Potrzebny plik `incydentariusz.jar` zbuduj wcześniej w katalogu repozytorium (wymaga JDK 21), a potem przenieś go z `incydentariusz-starter/target/`:

```bash
./mvnw -pl incydentariusz-starter -am package -DskipTests
```

| Klucz | Do czego służy | Gdzie jest |
|---|---|---|
| główny (`root-private.key`) | podpisuje klucze robocze | poza siecią, zaszyfrowany hasłem, z kopią zapasową |
| roboczy (`central-RRRR-MM-DD.env`) | podpisuje odpowiedzi centrali | w środowisku serwera centrali |

Klucz główny już istnieje, a jego część publiczna jest wbudowana w aplikację. **Nie twórz nowego:** wymagałby wydania nowej wersji i zaktualizowania wszystkich informatorów. Wydaj tylko klucz roboczy, na przykład na 90 dni:

```bash
java -jar incydentariusz.jar central-keys issue ./klucze/root-private.key ./klucze 90
```

Powstały plik ma dwie zmienne, które wkleisz do `.env` serwera. Klucza głównego nigdy nie kopiuj na serwer.

## 2. Wdrożenie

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
incydenty.koder95.pl {
	reverse_proxy app:8080
}
```

**`.env`**

```bash
INCYDENTARIUSZ_MODE=CENTRAL
INCYDENTARIUSZ_BASE_URL=https://incydenty.koder95.pl

# Zawartość pliku central-RRRR-MM-DD.env
INCYDENTARIUSZ_CENTRAL_KEY=
INCYDENTARIUSZ_CENTRAL_AUTHORIZATION=

# Hasło konta kontakt@koder95.pl, od 12 znaków; po pierwszym logowaniu usuń tę linię
INCYDENTARIUSZ_ADMIN_PASSWORD=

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

Port 587 wymaga zwykle `STARTTLS`, jak w przykładzie. Dla portu 465 zastąp tę linię przez `SPRING_MAIL_PROPERTIES_MAIL_SMTP_SSL_ENABLE=true`.

Zmiennej `INCYDENTARIUSZ_MAIN_INFORMANT_EMAIL` w centrali nie ustawiaj. Hasło administratora trafiłoby wtedy do innego konta niż konto właściciela. Pozostałe zmienne opisuje [README](../README.md#konfiguracja).

Uruchom serwis:

```bash
docker compose up -d
docker compose logs -f app
```

Tabele w bazie powstają same przy pierwszym starcie. Stan serwisu podaje `/actuator/health` (oczekiwany wynik: `UP`). W dzienniku powinien być wpis „Klucz roboczy centrali jest ważny do …”.

Serwer musi mieć wyjście do serwera poczty oraz do `services.nvd.nist.gov` i `cwe.mitre.org` (katalogi CVE i CWE). Bez katalogów w sieci ustaw `INCYDENTARIUSZ_CATALOG_ONLINE=false`.

Zanim pokażesz serwis innym, przejdź listę z [wymogów prawnych](PRAWO.md#zanim-uruchomisz-serwis): dane operatora, umowy z dostawcami, sprawdzenie regulaminu i polityki prywatności.

## 3. Pierwsze logowanie

1. Otwórz `/login` i zaloguj się jako `kontakt@koder95.pl` hasłem z `INCYDENTARIUSZ_ADMIN_PASSWORD`.
2. Dodaj klucz dostępu: klucz sprzętowy, Windows Hello, Touch ID albo telefon. Od tej pory jest potrzebny przy każdym logowaniu, a bez niego konto nie ma żadnych uprawnień.
3. Usuń `INCYDENTARIUSZ_ADMIN_PASSWORD` z `.env` i wykonaj `docker compose up -d`. Hasło zostaje w bazie jako skrót.

Klucz dostępu działa tylko pod adresem z `INCYDENTARIUSZ_BASE_URL`. Po zmianie domeny trzeba go dodać od nowa (zobacz [Problemy](#9-problemy)).

## 4. Rejestracja informatora

Zanim zaczniesz, uzyskaj od osoby prowadzącej instancję: nazwę, adres HTTPS instancji oraz slugi organizacji, których incydenty ma prowadzić.

1. **Załóż organizacje**, których jeszcze nie ma: „Organizacje” → „Załóż organizację”. Slug musi być taki sam jak u informatora i nie da się go później zmienić.
2. Otwórz stronę organizacji, która prowadzi instancję, i w części „Informatorzy” wybierz **„Zarejestruj”**.
3. Jeśli kreator o to poprosi, wybierz **„Utwórz grupę INF”**. To grupa na incydenty samej instancji informatora.
4. Podaj nazwę i adres, a potem wybierz **„Zarejestruj i wydaj token”**. Numer nada się sam, od `INF-0011`. Dla organizacji KDR można wybrać numer z puli `INF-0001`–`INF-0010`.
5. **Skopiuj token `inf_…`.** Widać go tylko raz. Przekaż go bezpiecznym kanałem, nie zwykłym e-mailem.
6. Na stronie informatora wybierz **„Aktywuj”**.
7. W części „Organizacje” **przypisz** organizacje, których incydenty ma prowadzić.

Przypisać można tylko organizację, która nie ma jeszcze incydentów w centrali, także szkiców. Inaczej numery nadane po obu stronach mogłyby się powtórzyć. Od przypisania numery nadaje wyłącznie informator.

Połączenie sprawdzisz w „Administracja” → „Synchronizacja”: przy informatorze pojawi się data ostatniego połączenia.

### Późniejsze zmiany

| Sytuacja | Co zrobić na stronie informatora |
|---|---|
| Token zgubiono albo wyciekł | „Wydaj nowy”. Poprzedni przestaje działać od razu |
| Trzeba wstrzymać połączenie | „Zawieś”, a później „Aktywuj” |
| Trzeba trwale odciąć dostęp | „Unieważnij” token |
| Zmienił się adres instancji | „Edytuj”. Pod ten adres prowadzi przycisk „Załączniki” |
| Organizacja odchodzi od informatora | „Zdejmij” przypisanie. Odebrane incydenty zostają, nadal tylko do odczytu |

Listę informatorów i ich oznaczenia widzi tylko administracja.

## 5. Zgłoszenia w centrali

Incydent organizacji przypisanej do informatora też można zgłosić w centrali. Zgłasza go członek zespołu tej organizacji w centrali.

1. Centrala zapisuje zgłoszenie bez numeru.
2. Informator odbiera je przy najbliższej synchronizacji, tworzy u siebie szkic i nadaje numer albo odmawia i podaje przyczynę.
3. Incydent pojawia się w centrali, gdy zespół u informatora go opublikuje.

Stan pokazuje strona „Przekazane zgłoszenia”, dostępna z listy incydentów. Odrzucone zgłoszenie można tam poprawić i wysłać ponownie. Po przyjęciu centrala usuwa jego treść.

Incydenty organizacji, których nie prowadzi żaden informator, obsługuje się w centrali w całości. Kolejne kroki są takie same jak u informatora: [Obsługa incydentu](INSTRUKCJA-INFORMATORA.md#6-obsługa-incydentu).

## 6. Powiązania z innymi organizacjami

Incydent może wskazywać, że dotknął także inną organizację. O takich powiązaniach rozstrzyga centrala: „Administracja” → „Powiązania”. Liczba przy zakładce to wnioski o ukrycie.

| Decyzja | Skutek |
|---|---|
| Potwierdź | Powiązanie jest publiczne, a organizacja nie może go już odrzucić |
| Ukryj / Pokaż | Ukryte widzi tylko zespół incydentu, zarządcy wskazanej organizacji i administracja |
| Odmów ukrycia | Powiązanie zostaje widoczne. Organizacja może złożyć nowy wniosek |
| Zerwij | Powiązanie znika. Ponowne wskazanie wymaga nowego potwierdzenia |

Informator pobiera te decyzje przy synchronizacji i stosuje je u siebie.

## 7. Pozostałe zadania administracji

Panel otwiera menu konta → „Moderacja”.

- **Moderacja:** szkice czekające na publikację oraz włączanie i wyłączanie kont. Wyłączone konto od razu traci dostęp. Tu też wyłączysz weryfikację kodem osobie, która straciła telefon.
- **Zgłoszenia treści:** każdy może zgłosić stronę, która łamie prawo albo regulamin. Rozpatrz zgłoszenie z uzasadnieniem; możesz od razu zablokować incydent. Zasady i terminy: [PRAWO.md](PRAWO.md#codzienna-obsługa).
- **Blokada i usuwanie treści:** na stronie incydentu, w części „Moderacja”. Blokada działa w centrali także po kolejnych zmianach od informatora, ale on sam dowiaduje się o niej tylko z e-maila do zarządców. Najlepiej napisz też do niego.
- **Zastrzeżone slugi:** nazwy, których nikt inny nie może użyć. `acme` i `kdr` są zastrzeżone na stałe.
- **Kategorie:** wspólny słownik. Centrala rozpoznaje kategorie informatorów po slugu, a nieznane pomija, więc warto ustalić z informatorami te same slugi.
- **Weryfikacja:** znacznik „Zweryfikowana” nadajesz na stronie organizacji.
- **Katalog CWE:** odświeża się sam co miesiąc. Ręcznie: „CVE / CWE” → „CWE” → „Importuj z MITRE”.

**Załączniki informatorów:** centrala nie ma ich plików i nie zna ich liczby. Wie najwyżej, że incydent ma co najmniej jeden, i tylko jeśli informator to udostępnił. Przycisk „Załączniki” prowadzi wtedy do panelu w instancji informatora, gdzie obowiązują tamtejsze konto i uprawnienia.

## 8. Utrzymanie

### Wymiana klucza roboczego

Na 14 dni przed końcem ważności centrala codziennie ostrzega w dzienniku. Po terminie przestaje podpisywać odpowiedzi, a informatorzy przestają się z nią łączyć. Ich własne incydenty działają dalej.

1. Wydaj nowy klucz jak w [kroku 1](#1-klucze). Zegar komputera musi być ustawiony poprawnie, bo o pierwszeństwie decyduje data wydania.
2. Zastąp obie zmienne w `.env` i wykonaj `docker compose up -d`.
3. Usuń plik `central-RRRR-MM-DD.env`.

**Gdy klucz roboczy wycieknie,** zrób to samo od razu. Informatorzy, którzy połączą się z centralą z nowym kluczem, przestają ufać wszystkim starszym. Do tego czasu stary działa do końca swojej ważności, więc nie wydawaj kluczy na dłużej, niż trzeba.

### Kopia zapasowa

Baza i załączniki tworzą całość, więc kopiuj je razem, przy zatrzymanej aplikacji:

```bash
docker compose stop app
docker compose exec -T postgres pg_dump -U incydentariusz -Fc incydentariusz > baza.dump
docker compose run --rm -T --no-deps --entrypoint tar app -C /data/attachments -cf - . > zalaczniki.tar
docker compose start app
```

Osobno, w bezpiecznym miejscu, przechowuj kopię pliku `.env`.

Odtworzenie zastępuje obecną zawartość bazy:

```bash
docker compose stop app
docker compose exec -T postgres pg_restore -U incydentariusz -d incydentariusz --clean --if-exists < baza.dump
docker compose run --rm -T --no-deps --entrypoint tar app -C /data/attachments -xf - < zalaczniki.tar
docker compose start app
```

Po odtworzeniu używaj najnowszego klucza roboczego, a nie tego z czasu kopii. Starszy informatorzy odrzucą.

### Aktualizacja

Najpierw zrób kopię zapasową. Potem w katalogu `wdrozenie`:

```bash
git -C ../incydentariusz pull
docker build -t incydentariusz:local ../incydentariusz
docker compose up -d
```

Z gotowym obrazem zamiast dwóch pierwszych poleceń zmień jego wersję w `compose.yaml`. Baza aktualizuje się sama przy starcie. Powrót do starszej wersji wymaga odtworzenia kopii sprzed aktualizacji.

## 9. Problemy

| Objaw | Co zrobić |
|---|---|
| Serwis nie startuje: „Tryb CENTRAL wymaga ważnego klucza roboczego i upoważnienia” | Dalsza część komunikatu mówi, czego brakuje. Sprawdź, czy obie zmienne pochodzą z tego samego pliku i czy termin nie minął |
| Serwis nie startuje: „INCYDENTARIUSZ_ADMIN_PASSWORD” | Hasło musi mieć od 12 znaków do 72 bajtów |
| Klucz dostępu nie działa | Adres w przeglądarce musi być dokładnie taki jak `INCYDENTARIUSZ_BASE_URL` |
| Zgubiono wszystkie klucze dostępu albo zmieniono domenę | Usuń je poleceniem poniżej, zaloguj się hasłem i od razu dodaj nowy |
| Informator widnieje jako „Jeszcze nie” połączony | Sprawdź, czy jest aktywny i ma ważny token. Przyczynę widać u informatora, w „Administracja” → „Synchronizacja” |
| Nie można przypisać organizacji | Ma już incydenty w centrali albo prowadzi ją inny informator |
| Nie dochodzą e-maile | Sprawdź zmienne `MAIL_…` i dziennik. Nieudaną wysyłkę powiadomień serwis ponawia kilka razy |

Zapasowy klucz dostępu chroni przed blokadą konta. Dodasz go w menu konta → „Bezpieczeństwo”, najlepiej na innym urządzeniu. Tam też usuniesz utracony klucz. Gdy przepadły wszystkie, usuń je w bazie:

```bash
docker compose exec postgres psql -U incydentariusz -c 'delete from user_credentials'
```

### Hasła i konta

- **Zapomniane hasło:** „Nie pamiętasz hasła?” na stronie logowania. Link przychodzi e-mailem i działa godzinę. Klucz dostępu właściciela jest nadal potrzebny.
- **Właściciel bez dostępu do poczty:** ustaw hasło przez `INCYDENTARIUSZ_ADMIN_PASSWORD` i uruchom serwis ponownie. Potem usuń tę linię, bo przy każdym starcie nadpisywałaby hasło zmienione w serwisie.
- **Utracony telefon i kody zapasowe:** osoby inne niż właściciel mogą chronić konto kodem z aplikacji. Gdy stracą do niego dostęp, wybierz przy koncie „Wyłącz weryfikację kodem” w „Administracja” → „Moderacja”. Najpierw upewnij się innym kanałem, że prosi właściwa osoba.
