# Incydentariusz — wymagania

Dokument jest źródłem prawdy o tym, **co** serwis ma robić i **jakich reguł** pilnować. Służy ludziom i agentom (AI) pracującym nad kodem. Jak budować i uruchamiać projekt, opisuje [README](../README.md), a zasady pracy w repozytorium [AGENTS.md](../AGENTS.md).

Oznaczenia stanu: ✅ zrobione · 🟡 częściowo · ⬜ do zrobienia. Numer w nawiasie to kamień milowy (KM), w którym wymaganie jest realizowane.

Identyfikatory wymagań (`R-…`) są stałe. Przy zmianie wymagania zmień jego treść, nie numer. Nowe wymagania dostają kolejny wolny numer w swojej sekcji.

---

## 1. Cel i zakres

Serwis do **publikowania, dokumentowania i diagnozowania incydentów bezpieczeństwa**, wzorowany na bazach podatności (CVE/NVD, GitHub Security Advisories, CWE).

- Każdy incydent ma publiczny identyfikator, ocenę ważności, status, oś czasu, wskaźniki kompromitacji (IoC), klasyfikację i powiązania z organizacjami i projektami.
- Subskrybenci śledzą wybrane organizacje, projekty, grupy incydentów i pojedyncze incydenty i dostają powiadomienia (w aplikacji i e-mailem).
- Ta sama aplikacja działa jako **centralny rejestr** albo jako **instancja informatora** zsynchronizowana z centralą (federacja, KM 8).

Poza zakresem: obsługa zgłoszeń typu helpdesk, czat, przechowywanie próbek złośliwego oprogramowania.

## 2. Słownik

| Pojęcie | Znaczenie |
|---|---|
| Organizacja (podmiot) | Właściciel incydentów. Ma slug (np. `acme`), który wchodzi do identyfikatora incydentu. |
| Grupa incydentów | Kategoria incydentów w obrębie organizacji (np. `web`). Slug grupy wchodzi do identyfikatora. |
| Projekt | System lub produkt organizacji, którego dotyczy incydent. Nie wchodzi do identyfikatora. |
| Członek zespołu | Konto z rolą w organizacji: zgłaszający, analityk albo zarządca. |
| Właściciel serwisu | Konto `kontakt@koder95.pl`, właściciel slugów ACME i KDR oraz kluczy centrali. |
| Główny informator | Administrator instancji wskazany przez `INCYDENTARIUSZ_MAIN_INFORMANT_EMAIL`. |
| Informator | Instancja zarejestrowana w centrali, z numerem `INF-NNNN` (KM 8). |
| Szkic | Incydent w statusie `DRAFT`, widoczny tylko dla zespołu organizacji. |
| Zadanie | Nazwana lista czynności (checklista), którą przypisane osoby z zespołu wykonują przy każdym incydencie organizacji (R-TASK-1). |

## 3. Identyfikator incydentu

- **R-ID-1** ✅ Format `INC-AAA-BBB-YYYY-NNNN`:
  - `AAA` to slug organizacji-właściciela;
  - `BBB` to slug grupy incydentów;
  - `YYYY` to rok utworzenia;
  - `NNNN` to kolejny numer w obrębie trójki (organizacja, grupa, rok), dopełniany zerami do 4 cyfr; od 10000 rośnie bez obcinania.

  Przykład: `INC-ACME-WEB-2026-0042`.
- **R-ID-2** ✅ Slugi organizacji i grup pasują do `[a-z0-9]{2,16}`: bez myślników, żeby identyfikator dało się jednoznacznie rozbić.
  - W identyfikatorze są pisane wielkimi literami.
  - W URL wielkość liter jest bez znaczenia.
  - Slugi projektów i kategorii mogą zawierać myślniki (`[a-z0-9](?:[a-z0-9-]{0,38}[a-z0-9])?`).
- **R-ID-3** ✅ Numer jest nadawany atomowo w transakcji tworzenia, bez luk i duplikatów przy równoległych zgłoszeniach (`INSERT … ON CONFLICT … DO UPDATE … RETURNING`).
- **R-ID-4** ✅ Identyfikator jest niezmienny.
  - Po pierwszym incydencie nie wolno zmienić slugu organizacji ani grupy; grupę można tylko zarchiwizować.
  - Incydentu nie przenosi się między grupami.
- **R-ID-5** ✅ Wpisanie identyfikatora w wyszukiwarkę przekierowuje wprost do incydentu, jeśli użytkownik może go zobaczyć.

## 4. Konta i uwierzytelnianie

- **R-AUTH-1** ✅ Rejestracja jest otwarta. Wymaga akceptacji regulaminu (R-LAW-3).
  - Nowe konto ma rolę czytelnika i jest nieaktywne do potwierdzenia adresu linkiem z e-maila.
  - Link jest ważny 24 h; w bazie przechowywany jest tylko skrót SHA-256 tokenu.
- **R-AUTH-2** ✅ Ponowna rejestracja niepotwierdzonego adresu tylko wysyła link ponownie (najwyżej raz na 5 min) i **nie zmienia hasła ani nazwy**. Rejestracja potwierdzonego adresu nic nie robi.
  - Odpowiedź jest zawsze taka sama, więc nie zdradza, czy konto istnieje.
- **R-AUTH-3** ✅ Wymogi hasła: co najmniej 12 znaków i najwyżej 72 bajty (ograniczenie bcrypt).
  - Hasła są przechowywane jako skrót (bcrypt z prefiksem algorytmu).
- **R-AUTH-4** ✅ Logowanie niepotwierdzonym kontem pokazuje osobny komunikat, ale dopiero po poprawnym haśle (bez wyliczania kont).
- **R-AUTH-5** ✅ Limity prób:
  - 5 nieudanych logowań na konto w 15 min;
  - 20 nieudanych logowań na adres IP w 15 min;
  - 5 rejestracji na adres IP na godzinę;
  - 5 próśb o nowe hasło na adres IP na godzinę;
  - 5 prób kodu (R-AUTH-12) na konto w 15 min.

  Udane logowanie i ustawienie nowego hasła zerują licznik konta. Licznik kodów jest osobny i zeruje go tylko poprawny kod. Stan limitów jest w pamięci jednej instancji.
- **R-AUTH-6** ✅ Właściciel serwisu ma stały adres `kontakt@koder95.pl`, którego nie da się skonfigurować. Konto powstaje przy starcie z potwierdzonym adresem.
- **R-AUTH-7** ✅ `INCYDENTARIUSZ_MAIN_INFORMANT_EMAIL` zakłada przy starcie konto administratora instancji. To konto nie ma praw do slugów ACME/KDR.
- **R-AUTH-8** ✅ `INCYDENTARIUSZ_ADMIN_PASSWORD` ustawia hasło przy każdym starcie: głównemu informatorowi, a gdy go nie wskazano (centrala), właścicielowi serwisu.
  - Puste nie zmienia hasła.
  - Hasło niespełniające R-AUTH-3 zatrzymuje start, a komunikat błędu nie zawiera hasła.
- **R-AUTH-9** ✅ Właściciel serwisu loguje się **hasłem i kluczem dostępu (WebAuthn)** w tej samej sesji.
  - Po samym haśle trafia na `/login/passkey` i nie ma żadnych uprawnień (także na stronach publicznych jest traktowany jak gość).
  - Pierwszy klucz można dodać po samym haśle. Każdy kolejny tylko po potwierdzeniu istniejącym kluczem.
  - Zapasowe klucze dodaje się i usuwa w „Bezpieczeństwo” (`/account/security`). Ostatniego nie da się usunąć.
  - Pozostałe konta mogą włączyć weryfikację kodem (R-AUTH-12), ale nie muszą.
- **R-AUTH-10** ✅ Klucze WebAuthn są związane z domeną i źródłem z `INCYDENTARIUSZ_BASE_URL`.
- **R-AUTH-11** ✅ **Odzyskiwanie hasła** jednorazowym linkiem z e-maila („Nie pamiętasz hasła?” przy logowaniu). Tym samym linkiem zmienia się znane hasło („Bezpieczeństwo” w ustawieniach konta).
  - Link jest ważny godzinę, a kolejny można wysłać po 5 minutach i unieważnia on poprzedni. W bazie jest tylko skrót SHA-256 tokenu.
  - Odpowiedź jest zawsze taka sama, więc nie zdradza, czy konto istnieje. Wiadomość wychodzi w tle.
  - Nowe hasło kończy wszystkie sesje konta i potwierdza adres e-mail. Osoba dostaje wiadomość o zmianie.
  - Nie omija drugiego składnika: klucz dostępu i kod są nadal wymagane.
  - Konto wyłączone i konto bez hasła nie dostają linku. Dzięki temu właściciel serwisu nie może w ten sposób wejść do instancji informatora.
- **R-AUTH-12** ✅ **Weryfikacja kodem z aplikacji uwierzytelniającej** (TOTP, np. Google Authenticator) jest dobrowolna i włącza ją każda osoba na swoim koncie (`/account/security`).
  - Włączenie wymaga hasła i kodu z aplikacji. Kod QR powstaje na serwerze; obok jest klucz do wpisania ręcznie.
  - Po samym haśle konto nie ma żadnych uprawnień, także na stronach publicznych, i trafia na `/login/code`.
  - Każdy kod działa raz. Serwis przyjmuje też kod z sąsiedniego okna 30 s.
  - Przy włączeniu powstaje 10 jednorazowych kodów zapasowych, pokazywanych raz (w bazie tylko skróty). Można utworzyć nowe, co unieważnia dawne.
  - Wyłączenie i nowe kody zapasowe wymagają kodu. Osobie, która straciła telefon i kody zapasowe, weryfikację wyłącza administrator; swojej tą drogą nie wyłączy.
  - O włączeniu i wyłączeniu osoba dostaje e-mail.
  - Sekret jest w bazie zaszyfrowany (AES-256-GCM) kluczem `INCYDENTARIUSZ_SECRETS_KEY`. Bez tego klucza nie da się włączyć weryfikacji. Po jego utracie lub zmianie działają tylko kody zapasowe, a serwis zgłasza to w dzienniku przy starcie.
  - Konto właściciela serwisu używa klucza dostępu (R-AUTH-9), więc kodów nie włącza.

## 5. Role i uprawnienia

Role instancji: `READER` (każde konto) i `ADMIN` (administrator instancji, może wszystko). Role w organizacji (członkostwo) budują się na sobie: `REPORTER` < `ANALYST` < `MANAGER`.

| Działanie | Gość | Czytelnik | Zgłaszający | Analityk | Zarządca | Admin |
|---|---|---|---|---|---|---|
| Opublikowane incydenty (nagłówek, podsumowanie) | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| Założenie organizacji (R-ORG-5) | — | ✓ | ✓ | ✓ | ✓ | ✓ |
| Ukryte szczegóły (R-INC-8) | — | — | ✓ | ✓ | ✓ | ✓ |
| Szkice organizacji | — | — | ✓ | ✓ | ✓ | ✓ |
| Zgłoszenie incydentu (szkic) | — | — | ✓ | ✓ | ✓ | ✓ |
| Przekazane zgłoszenia organizacji (R-FED-8) | — | — | ✓ | ✓ | ✓ | ✓ |
| Wycofanie i poprawienie cudzego zgłoszenia (R-FED-8) | — | — | — | ✓ | ✓ | ✓ |
| Edycja i usunięcie **własnego** szkicu | — | — | ✓ | ✓ | ✓ | ✓ |
| Edycja dowolnego incydentu organizacji | — | — | — | ✓ | ✓ | ✓ |
| Publikacja i zmiany statusu | — | — | — | ✓ | ✓ | ✓ |
| CVE/CWE, stan naprawy i raport naprawczy przed publikacją | — | — | — | ✓ | ✓ | ✓ |
| Zależności projektu i ich CVE/CWE (zastrzeżone, R-DEP-3) | — | — | — | ✓ | ✓ | ✓ |
| Grupy incydentów, skład zespołu | — | — | — | — | ✓ | ✓ |
| Potwierdzanie wskazań organizacji w cudzych incydentach (R-INC-10) | — | — | — | — | ✓ | ✓ |
| Rozstrzyganie o powiązaniach w centrali (R-INC-12) | — | — | — | — | — | ✓ |
| Edycja słownika kategorii (R-INC-14) | — | — | — | — | — | ✓ |
| Podgląd zadań i checklist incydentu (R-TASK-4) | — | — | ✓ | ✓ | ✓ | ✓ |
| Odhaczanie checklisty (R-TASK-2) | — | — | przypisane | przypisane | przypisane | ✓ |
| Tworzenie zadań i przypisywanie osób (R-TASK-1) | — | — | — | — | ✓ | ✓ |
| Zgłoszenie treści (R-LAW-6) | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| Zablokowany incydent organizacji (R-LAW-7) | — | — | ✓ | ✓ | ✓ | ✓ |
| Decyzje o zgłoszeniach, blokada, usuwanie treści | — | — | — | — | — | ✓ |
| Panel `/admin` | — | — | — | — | — | ✓ |
| Informatorzy: lista, szczegóły, rejestracja | — | — | — | — | — | ✓ |

- **R-ROLE-1** ✅ Uprawnienia w organizacjach sprawdza jedno miejsce: `AccessPolicy` (moduł core). Kontrolery nie powielają tych reguł.
- **R-ROLE-2** ✅ Cudzy szkic odpowiada **404** (nie zdradza, że istnieje). Brak uprawnień do istniejącego zasobu daje **403**.
- **R-ROLE-3** ✅ Do zespołu można dodać tylko konto z potwierdzonym adresem.
  - Organizacja zawsze ma co najmniej jednego zarządcę: nie da się usunąć ani zdegradować ostatniego.
- **R-ROLE-4** ✅ Twórca organizacji zostaje jej zarządcą.
- **R-ROLE-5** ✅ Wyłączone konto traci wszystkie uprawnienia, a jego trwająca sesja się kończy. Konta wyłącza i włącza administrator; nie może wyłączyć własnego konta ani konta właściciela serwisu.
- **R-ROLE-6** ✅ Informatorzy są widoczni tylko dla administracji instancji: `/informants`, `/informants/{numer}` i `/orgs/{slug}/informants/**` wymagają roli `ADMIN` (gość trafia do logowania, inne konta dostają 403). Rejestr i odnośniki do niego są tylko w centrali. Pozostałym nie pokazuje się też odnośników ani oznaczeń informatorów: pozycji w menu i stopce, licznika na stronie głównej, sekcji na stronie organizacji, oznaczeń „przez informatora” i „prowadzona przez” ani numeru `INF-NNNN` tej instancji.

## 6. Organizacje, grupy, projekty, zastrzeżone slugi

- **R-ORG-1** ✅ Organizacja ma slug, nazwę, stronę WWW, opis, znacznik weryfikacji i właściciela.
- **R-ORG-2** ✅ Slugi `acme` i `kdr` należą do właściciela serwisu. Chroni je tabela `reserved_slug` oraz lista z konfiguracji (`INCYDENTARIUSZ_RESERVED_SLUGS`), więc działa to także bez centrali.
  - Porównanie bez względu na wielkość liter.
  - Zastrzeżenia dodaje i zdejmuje tylko administrator. Slugów z listy w konfiguracji nie da się zwolnić.
- **R-ORG-3** ✅ Grupy incydentów są własne dla każdej organizacji; slug grupy jest unikalny w organizacji. Zarchiwizowana grupa nie przyjmuje nowych incydentów.
- **R-ORG-4** ✅ Slug grupy `inf` jest zastrzeżony dla incydentów samej instancji informatora. Tworzy ją administrator (w kreatorze rejestracji albo na stronie grup), a jej slugu nie można zmienić.
- **R-ORG-5** ✅ Organizację może założyć każde konto z potwierdzonym adresem; zostaje jej zarządcą (R-ROLE-4). Zastrzeżone slugi pozostają chronione (R-ORG-2). Znacznik weryfikacji nadaje i zdejmuje tylko administrator. Zarządca zmienia nazwę, stronę i opis organizacji oraz dodaje i zmienia projekty. Adresy stron i repozytoriów muszą być pełnymi adresami HTTP lub HTTPS.

## 7. Incydenty

- **R-INC-1** ✅ Pola:
  - tytuł (do 300 znaków, wymagany);
  - podsumowanie (do 1000);
  - opis w Markdownie (do 100 000);
  - wpływ, przyczyna źródłowa, rekomendacje (Markdown, do 10 000 każde);
  - ważność;
  - projekt;
  - data wykrycia (wymagana) i wystąpienia (nie później niż wykrycie); w obu można pominąć godzinę, gdy nie jest znana. Wtedy widać samą datę, a kolejność sprawdza się według dni;
  - kategorie (R-INC-14);
  - rodzaj danych przy wycieku (R-INC-13);
  - załączniki (R-INC-11);
  - autor.
- **R-INC-2** ✅ Ważność: `CRITICAL`, `HIGH`, `MEDIUM`, `LOW`, `INFORMATIONAL`.
- **R-INC-3** ✅ Statusy i dozwolone przejścia:

  | Z | Do |
  |---|---|
  | `DRAFT` | `PUBLISHED` |
  | `PUBLISHED` | `INVESTIGATING`, `MITIGATED`, `RESOLVED`, `REJECTED` |
  | `INVESTIGATING` | `MITIGATED`, `RESOLVED`, `REJECTED` |
  | `MITIGATED` | `INVESTIGATING`, `RESOLVED` |
  | `RESOLVED`, `REJECTED` | `INVESTIGATING` |

  Inne przejścia są odrzucane z komunikatem. Publikacja ustawia `published_at`, przejście do `RESOLVED` ustawia `resolved_at`, a wyjście z `RESOLVED` je czyści. Wejście do dalszych etapów z `PUBLISHED` i ponowne otwarcie z `REJECTED` wymagają określenia słabości (R-VULN-7).
- **R-INC-4** ✅ Usunąć można tylko szkic. Opublikowany incydent zespół może najwyżej odrzucić (`REJECTED`), a administrator zablokować (R-LAW-7).
- **R-INC-5** ✅ Markdown jest renderowany do bezpiecznego HTML.
  - commonmark z sanityzacją OWASP;
  - surowy HTML jest wyświetlany jako tekst;
  - dozwolone nagłówki, listy, linki, kod i tabele.
- **R-INC-6** ✅ Lista incydentów:
  - filtry: ważność, status, organizacja, grupa, projekt, kategoria, zakres dat wykrycia (grupa i projekt po wybraniu organizacji);
  - wyszukiwanie pełnotekstowe w PostgreSQL (`websearch_to_tsquery`, wagi: tytuł A, podsumowanie B, opis C);
  - strona ma 50 pozycji, z przejściem do następnych; wyszukiwanie zwraca najwyżej 1000 dopasowań.
- **R-INC-7** ✅ Zapisywany jest autor incydentu. „Zgłosił” widzi tylko zespół organizacji; w odpowiedzi dla pozostałych osób tej nazwy nie ma.
- **R-INC-8** ✅ **Ukrywanie szczegółów.** Osoba, która może edytować incydent, może ukryć jego szczegóły przed osobami spoza organizacji (`details_hidden`).
  - **Publicznie zostają:** identyfikator, tytuł, ważność, status, organizacja, grupa, kategorie, daty i podsumowanie.
  - **Ukryte są:** opis, rodzaj danych (R-INC-13), diagnoza (wpływ, przyczyna, rekomendacje), oś czasu, IoC, CVE/CWE, źródła, dodatkowe podmioty, powiązane incydenty, historia zmian i raport naprawczy.
  - Ukryta treść **nie może trafić do odpowiedzi HTTP** (jest usuwana z modelu widoku w kontrolerze, nie tylko w szablonie). Dotyczy to także API i kanału Atom (R-UI-6).
  - Wyszukiwarka dopasowuje ukryte incydenty tylko po tytule i podsumowaniu.
  - Przy edycji ukrycie i nowa treść zapisują się razem, w jednej transakcji.
  - Osoby spoza organizacji nie dostają informacji, że szczegóły ukryto: strona wygląda jak incydent, który ma tylko podsumowanie. Komunikat „Szczegóły ukryte publicznie” widzi tylko zespół.
- **R-INC-9** ✅ **Historia zmian** (`incident_revision`: kolejne rewizje ze snapshotem treści, autorem i czasem).
  - Rewizję tworzy utworzenie szkicu, zmiana treści, widoczności i statusu. Jeden zapis daje jedną rewizję, a zapis bez zmian żadnej. Oś czasu, IoC, źródła i CVE/CWE nie wchodzą do rewizji.
  - Zespół widzi 10 ostatnich rewizji na stronie incydentu, a w widoku `/incidents/{id}/revisions/{n}` pełną treść z wartościami przed zmianą i po niej.
  - Osoby spoza zespołu, które widzą szczegóły, dostają tylko listę zmian: co i kiedy, bez dawnej treści, autora i numeru. Lista pomija szkic, zmiany zapisane przy ukrytych szczegółach i samo ukrycie albo odsłonięcie (R-INC-8).
  - Incydenty starsze niż historia mają pierwszą rewizję z treścią z chwili jej włączenia.
- **R-INC-10** ✅ Dodatkowe dotknięte organizacje i projekty (`incident_affected`), wybierane w formularzu incydentu spośród zarejestrowanych. Należą do szczegółów (R-INC-8). Nie dają wskazanej organizacji żadnych uprawnień i nie zmieniają filtrów ani subskrypcji, które działają według organizacji-właściciela.
  - **Wskazanie obcej organizacji albo jej projektu wymaga potwierdzenia** przez zarządcę tej organizacji (`/orgs/{slug}/affected`, karta „Wskazania” z liczbą oczekujących). Własne projekty nie wymagają potwierdzenia.
  - Do potwierdzenia, i po odrzuceniu, wskazanie widzi tylko zespół incydentu i zarządca wskazanej organizacji. Nie tworzy powiązań (R-DIAG-3), a publiczna historia zmian o nim nie wspomina.
  - Zarządca widzi prośbę dopiero, gdy incydent jest opublikowany, a jego szczegóły są jawne. U informatora decyzję może później zmienić, a w centrali potwierdzenie jest ostateczne (R-INC-12). Ponowne wskazanie po usunięciu wymaga nowej decyzji.
- **R-INC-12** ✅ **Centrala rozstrzyga o powiązaniach** incydentów z obcymi organizacjami (R-INC-10), gdy incydent jest w centrali. Robi to administrator w panelu `/admin/affected`:
  - **potwierdza** powiązanie, także odrzucone wcześniej przez organizację;
  - **ukrywa** je albo przywraca. Ukryte widzi tylko zespół incydentu, zarządcy wskazanej organizacji i administrator; nie tworzy też powiązań (R-DIAG-3);
  - **zrywa** je, czyli usuwa. Zespół widzi to w historii zmian, a ponowne wskazanie wymaga nowego potwierdzenia.
  - Potwierdzonego powiązania organizacja nie może odrzucić, niezależnie od tego, kto je potwierdził. Może natomiast wnioskować o jego ukrycie, z opcjonalnym uzasadnieniem. Sam wniosek niczego nie ukrywa, a po odmowie można złożyć nowy.
  - U informatora panel i wnioski nie są dostępne. Wyjątkiem jest wniosek o ukrycie powiązania, które centrala już zna (R-FED-10).
- **R-INC-13** ✅ **Rodzaj danych przy wycieku.** Gdy incydent ma kategorię oznaczoną jako „dotyczy wycieku danych”, można wskazać, jakie dane wyciekły albo mogły wyciec.
  - Wybiera się dowolnie wiele pozycji ze stałej listy (np. dane identyfikacyjne, PESEL i dokumenty, loginy i hasła, karty płatnicze, dane o zdrowiu, dane dzieci, kod źródłowy) i można dodać uściślenie do 300 znaków. „Inne dane” wymagają uściślenia.
  - Wskazanie nie jest obowiązkowe, bo na początku rodzaj danych bywa nieznany. Bez kategorii wycieku nie da się go zapisać.
  - Należy do szczegółów (R-INC-8), trafia do historii zmian, API i centrali.
- **R-INC-14** ✅ **Słownik kategorii** ma dwa poziomy i jest wspólny dla wszystkich organizacji. Administrator dodaje kategorie, zmienia ich nazwę, opis, kategorię nadrzędną i oznaczenie wycieku danych oraz usuwa nieużywane (`/admin/categories`).
  - Slug jest stały, bo rozpoznają po nim kategorię filtry, API i centrala.
  - Zmiana nazwy od razu działa we wszystkich incydentach i nie jest zmianą incydentu; dawne rewizje zachowują dawną nazwę.
  - Nie można usunąć kategorii używanej przez incydent ani mającej podkategorie. Nie można zdjąć oznaczenia wycieku, gdy przy incydentach z tą kategorią wskazano już rodzaj danych.
  - Każda instancja ma własny słownik. Centrala pomija kategorie, których slugu nie zna.
- **R-INC-11** ✅ (KM 7) **Załączniki** są dostępne tylko dla zespołu organizacji i administratora.
  - Pliki leżą na podpiętym wolumenie, a w bazie są tylko ich dane (nazwa, typ, rozmiar, skrót SHA-256, autor, czas).
  - Zespół przegląda i pobiera załączniki w panelu załączników organizacji. Na stronie incydentu z co najmniej jednym załącznikiem zespół widzi przycisk „Załączniki”, który prowadzi do panelu z załącznikami tego incydentu.
  - Formaty dokumentów: PDF, DOCX, XLSX, ODT, ODS, TXT i CSV, do 10 MB. Typ jest sprawdzany po zawartości; dokumenty z makrami (DOCM, XLSM) i zaszyfrowane są odrzucane.
  - Przegląda i pobiera cały zespół. Dodaje i usuwa ten, kto może edytować incydent: analityk, zarządca, administrator albo autor własnego szkicu.
  - Plik jest zawsze pobierany, nigdy otwierany w serwisie. Usunięcie szkicu usuwa jego pliki.
  - Osoby spoza zespołu nie dowiadują się, że załączniki istnieją. Dodanie i usunięcie pliku nie zmienia daty aktualizacji ani historii zmian incydentu.

### Zadania zespołu

- **R-TASK-1** ✅ (KM 7) **Zadanie** to nazwana lista czynności, które dana rola może wykonywać przy każdym incydencie organizacji. Zadania tworzy, zmienia i archiwizuje zarządca.
  - Zadanie ma nazwę, wymaganą rolę (`REPORTER`, `ANALYST` albo `MANAGER`) i uporządkowane kroki checklisty.
  - Do zadania można przypisać kilka osób z zespołu, z rolą co najmniej równą wymaganej. Jedna osoba może mieć wiele zadań.
  - Przypisanie **nie daje żadnych uprawnień**. Wymagana rola nie może być niższa niż ta, której potrzebują akcje zadania (R-TASK-3).
  - Usunięcie z zespołu albo obniżenie roli poniżej wymaganej usuwa przypisanie.
- **R-TASK-2** ✅ (KM 7) **Checklista incydentu.** Każdy incydent organizacji, także szkic, ma checklistę każdego aktywnego zadania.
  - Checklista jest wspólna dla przypisanych osób: krok odhacza jedna z nich, a pozostałe widzą kto i kiedy.
  - Odhaczenie można cofnąć. Nie cofa to skutków akcji.
  - Zmiana zadania obejmuje incydenty niezakończone. W `RESOLVED` i `REJECTED` checklista zostaje taka, jaka była przy zakończeniu. Odhaczone kroki zachowują treść z chwili odhaczenia, także gdy krok usunięto potem z zadania.
  - Ponowne otwarcie incydentu przywraca bieżące zadania, z zachowaniem odhaczeń.
- **R-TASK-3** ✅ (KM 7) **Akcje.** Krok albo ukończenie całej checklisty zadania może wyzwalać akcję: zmianę statusu incydentu (także publikację) albo publikację raportu naprawczego.
  - Akcję wykonuje osoba odhaczająca, z własnymi uprawnieniami i według tych samych reguł co ręcznie (R-INC-3, R-VULN-4, R-VULN-7). W historii i powiadomieniach wygląda jak jej zwykłe działanie.
  - Gdy reguła odmawia, krok zostaje nieodhaczony, a komunikat mówi, czego brakuje.
  - Interfejs pokazuje skutek przed odhaczeniem, np. „zmieni status na: Złagodzony”.
  - Gdy akcje zadania zmieniono po otwarciu strony, odhaczenie jest odrzucane, aż osoba zobaczy nowy skutek.
  - Akcja wykonuje się w incydencie najwyżej raz; ponowne odhaczenie jej nie powtarza.
  - Akcja nigdy nie cofa incydentu do wcześniejszego etapu ani nie otwiera zakończonego. Gdy incydent jest już w docelowym statusie lub dalej, krok się odhacza bez zmiany statusu.
- **R-TASK-4** ✅ (KM 7) Zadania, przypisania i checklisty widzi tylko zespół organizacji i administrator. Nie trafiają na strony publiczne, do API, kanału Atom, powiadomień osób spoza zespołu ani do centrali (KM 8).
- **R-TASK-5** ✅ (KM 7) **Widok „Moje zadania”** (`/account/tasks`) pokazuje zalogowanej osobie nieodhaczone kroki zadań, do których jest przypisana, we wszystkich jej organizacjach.
  - Obejmuje incydenty niezakończone, także szkice. Kroki są pogrupowane według incydentu, a incydenty ułożone od najwyższej ważności, potem od najdawniej wykrytych.
  - Krok można odhaczyć od razu w tym widoku, na zasadach z R-TASK-2 i R-TASK-3. Nazwa incydentu prowadzi do jego strony.
  - Krok odhaczony przez inną przypisaną osobę znika z widoku, bo checklista jest wspólna.
  - Można filtrować po organizacji i zadaniu. Odnośnik w menu konta widzą osoby, które mają przypisane zadanie.

## 8. Diagnoza (KM 7)

- **R-DIAG-1** ✅ Oś czasu według faz NIST 800-61: `DETECTION`, `ANALYSIS`, `CONTAINMENT`, `ERADICATION`, `RECOVERY`, `NOTE`. Każdy wpis ma datę (nie z przyszłości), opcjonalną godzinę, treść w Markdownie (do 10 000 znaków) i autora, którego widzi tylko zespół. Wpisy są pogrupowane według dat, a pod datą ułożone według godzin; wpisy bez godziny są na początku dnia.
- **R-DIAG-2** ✅ IoC typów `IP`, `DOMAIN`, `URL`, `FILE_HASH`, `IDENTITY`, `FILE`, `OTHER`, z wartością i notatką (wymaganą dla `OTHER`).
  - Wartość jest sprawdzana i normalizowana według typu, także z zapisu rozbrojonego (`hxxps://zly[.]example`), więc ten sam wskaźnik ma zawsze tę samą postać. W incydencie może wystąpić raz.
  - Sekcja IoC krótko wyjaśnia, czym są wskaźniki, co oznaczają ich rodzaje i jak z nich skorzystać.
  - Wartości są pokazywane jako tekst, nigdy jako link do wskazanego adresu.
- **R-DIAG-3** ✅ Wyszukiwanie po IoC (`/incidents?ioc=…`) i powiązane incydenty (wspólne IoC, kategorie, podmioty) w szczegółach incydentu.
  - Szukana jest dokładna wartość po normalizacji, także z zapisu rozbrojonego. Obok każdego IoC jest odnośnik do incydentów z tym samym wskaźnikiem.
  - Powiązanych jest najwyżej 5: najpierw wspólne IoC, potem podmioty i kategorie, z podanym powodem. Sama wspólna organizacja-właściciel nie wystarcza.
  - Incydent o ukrytych szczegółach (R-INC-8) znajdzie się po IoC i potwierdzonych dodatkowych podmiotach tylko temu, kto widzi jego szczegóły.
- **R-DIAG-4** ✅ Źródła: etykieta i pełny adres `https`, np. komunikat producenta.
- **R-DIAG-5** ✅ Oś czasu, IoC i źródła dodaje, poprawia i usuwa osoba, która może edytować incydent. Należą do szczegółów (R-INC-8). Przy ukrytych szczegółach ich zmiana nie przesuwa publicznej daty aktualizacji incydentu.

## 9. CVE / CWE i raporty naprawcze (KM 6)

- **R-VULN-1** ✅ Lokalne katalogi:
  - CVE trafiają do katalogu przy podpinaniu: z NVD API 2.0 (opcjonalny klucz API `INCYDENTARIUSZ_CATALOG_NVD_API_KEY`) albo ręcznie z tytułem i oceną, gdy NVD nie zna wpisu lub nie odpowiada. Z NVD brany jest tytuł (nazwa CISA albo pierwsze zdanie opisu), ocena (CVSS 4.0, potem 3.1, 3.0, 2.0; najpierw ocena główna) i CWE. Podpięte CVE z NVD starsze niż 7 dni są odświeżane codziennie w tle, najwyżej 20 naraz;
  - CWE: import z archiwum XML MITRE (bez encji zewnętrznych, bez wpisów wycofanych; rodzic z widoku 1000). Import rusza w tle, gdy katalog jest pusty albo starszy niż 30 dni, a administrator uruchamia go ręcznie na stronie `/cwe`. Import dodaje i aktualizuje wpisy, nigdy ich nie usuwa;
  - `INCYDENTARIUSZ_CATALOG_ONLINE=false` wyłącza pobieranie z sieci: zostaje lokalny katalog i wpisy ręczne. Ogólne słabości (wszystkie filary i klasy CWE) są w bazie od początku, więc incydent da się klasyfikować także bez sieci.
- **R-VULN-2** ✅ Analityk podpina CVE/CWE do incydentu (identyfikator bez względu na wielkość liter, opcjonalnie projekt organizacji) z autouzupełnianiem z lokalnego katalogu. Ten sam wpis można podpiąć do incydentu tylko raz. CWE przypisane przez NVD do podpiętych CVE są podpowiadane do podpięcia jednym kliknięciem.
- **R-VULN-3** ✅ Stany naprawy i dozwolone przejścia:
  - `SUSPECTED` → `CONFIRMED`, `NOT_AFFECTED`;
  - `CONFIRMED` → `REMEDIATED`, `RISK_ACCEPTED`, `NOT_AFFECTED`;
  - `REMEDIATED` → `CONFIRMED` (powrót luki);
  - `RISK_ACCEPTED` → `CONFIRMED`, `REMEDIATED`;
  - `NOT_AFFECTED` → `SUSPECTED`.

  Nowy wpis jest `SUSPECTED` albo `CONFIRMED`. `REMEDIATED` wymaga wersji naprawczej albo notatki, `RISK_ACCEPTED` uzasadnienia w notatce. System zapisuje, kto i kiedy oznaczył wpis jako usunięty.
- **R-VULN-4** ✅ Raport naprawczy można opublikować, gdy:
  - incydent jest `MITIGATED` lub `RESOLVED`;
  - żaden wpis CVE/CWE nie ma statusu `SUSPECTED`;
  - podsumowanie (Markdown, sanityzowane) jest uzupełnione.

  Publikacja zapisuje migawkę wpisów (usunięte, nieusunięte z uzasadnieniem, otwarte) i powiadamia subskrybentów. Ponowna publikacja zastępuje migawkę. Bieżący stan naprawy widzą tylko analitycy organizacji; pozostali widzą wyłącznie ostatnią opublikowaną migawkę (ochrona niezałatanych luk), a przy ukrytych szczegółach (R-INC-8) nic.
- **R-VULN-5** ✅ `/cve/{id}` i `/cwe/{id}` pokazują incydenty z danym wpisem i stan ich naprawy: analityk organizacji widzi bieżący stan swoich incydentów, pozostali stan z opublikowanych raportów. Liczby incydentów w katalogu i „Najczęstsze CWE” na stronie głównej liczą tylko opublikowane raporty incydentów o jawnych szczegółach.
- **R-VULN-6** ✅ Ocena CVSS incydentu nie jest wpisywana w formularzu. Szczegóły incydentu pokazują najwyższą ocenę CVSS spośród podpiętych CVE widocznych dla oglądającego, z odnośnikiem do CVE, z którego pochodzi (CWE nie mają własnej oceny). Przy ukrytych szczegółach (R-INC-8) ocena jest ukryta razem z listą CVE.
- **R-VULN-7** ✅ **Etap określania słabości przed analizą.** Opublikowany incydent (`PUBLISHED`) jest w etapie określania słabości; interfejs pokazuje go zespołowi jako „Określanie słabości”.
  - **Cel:** CWE wskazuje prawdopodobną przyczynę incydentu. To szacunek z początku obsługi, który analiza może zmienić, ale pomaga analitykom zrozumieć kontekst. Interfejs wyjaśnia to zespołowi przy wymaganiu CWE, w zakładce CVE/CWE i w komunikacie odmowy.
  - Przejście do `INVESTIGATING`, a także od razu do `MITIGATED` albo `RESOLVED`, wymaga co najmniej jednego podpiętego CWE. Wystarczy słabość ogólna (np. filar lub klasa, jak CWE-20, CWE-284, CWE-707); dokładniejsze CWE dochodzą w trakcie analizy.
  - Samo CVE nie wystarcza, ale CWE przypisane mu przez NVD są podpowiadane do podpięcia (R-VULN-2).
  - Odrzucenie (`REJECTED`) nie wymaga określenia słabości. Ponowne otwarcie odrzuconego incydentu (przejście do `INVESTIGATING`) już tak.
  - Po wyjściu z etapu (`INVESTIGATING`, `MITIGATED`, `RESOLVED`) nie da się odpiąć ostatniego CWE incydentu; można je najpierw zastąpić innym.
  - Odmowa przejścia mówi, czego brakuje, i prowadzi do zakładki CVE/CWE. Incydenty, które już są dalej niż `PUBLISHED`, nie są cofane.

- **R-VULN-8** ✅ **Katalog CVE nie zdradza nieopublikowanych prac.** Lista, strona wpisu (404), podpowiedzi, liczniki i „CVE z tą słabością” pokazują:
  - wszystkim: CVE z opublikowanych raportów incydentów o jawnych szczegółach;
  - członkom organizacji: także CVE z jej opublikowanych raportów przy ukrytych szczegółach;
  - analitykom organizacji: także wszystkie CVE podpięte do jej incydentów;
  - administratorowi: cały katalog.

### Zależności projektów

- **R-DEP-1** ✅ W przestrzeni projektu (`/projects/{org}/{slug}/dependencies`) analityk i zarządca organizacji prowadzą listę zależności:
  - nazwa, wersja (albo zakres wersji) i ekosystem (np. Maven, npm, PyPI, NuGet, obraz kontenera, pakiet systemowy), opcjonalnie identyfikator purl;
  - zależność jest unikalna w projekcie po ekosystemie, nazwie i wersji;
  - zależności można dodawać, poprawiać i usuwać.
- **R-DEP-2** ✅ Do zależności podpina się CVE i CWE z lokalnego katalogu na tych samych zasadach co do incydentu (R-VULN-1, R-VULN-2), z ich stanem (R-VULN-3) i wersją naprawczą. W zakładce CVE/CWE incydentu analityk widzi podpowiedź, które zależności projektów organizacji mają to samo CVE, z ich stanem i wersją naprawczą. Podpięte CVE są odświeżane z NVD tak samo jak CVE incydentów.
- **R-DEP-3** ✅ **Zależności i ich CVE/CWE są zastrzeżone.**
  - Widzą je tylko analitycy i zarządcy organizacji oraz administrator. Gość trafia na logowanie, inne konta dostają 403, a odnośniki do zależności się nie wyświetlają.
  - Nie trafiają do: publicznych stron projektu i incydentów, wyszukiwarki, katalogów `/cve` i `/cwe` (listy incydentów, liczniki, „Najczęstsze CWE”), raportów naprawczych, powiadomień i e-maili, API, kanału Atom ani synchronizacji z centralą (KM 8).
  - CVE znane tylko z zależności jest poza katalogiem także dla analityków organizacji: widzą je przy zależności, bez odnośnika do `/cve`. Cały katalog widzi tylko administrator (R-VULN-8).
  - Jak przy R-INC-8, dane są usuwane z modelu w kontrolerze i serwisach, nie tylko ukrywane w szablonie.

## 10. Subskrypcje i powiadomienia (KM 5)

- **R-SUB-1** ✅ Konto subskrybuje organizację, projekt, grupę incydentów albo pojedynczy incydent („Obserwuj”). Każda subskrypcja ma próg ważności (domyślnie wszystkie) i kanał:
  - tylko w aplikacji;
  - e-mail od razu;
  - e-mail raz dziennie (podsumowanie o 7:00 w strefie serwisu, tylko gdy coś się wydarzyło).

  Nowa subskrypcja dostaje domyślny kanał konta (ustawienia w `/account/subscriptions`). Gość zamiast przycisku subskrypcji dostaje link do logowania. Incydentu, którego konto nie widzi (cudzy szkic), nie da się obserwować (404).
- **R-SUB-2** ✅ Te zdarzenia tworzą powiadomienia po zatwierdzeniu transakcji (`AFTER_COMMIT`):
  - ✅ publikacja incydentu;
  - ✅ zmiana statusu;
  - ✅ nowy wpis osi czasu (poprawki wpisu nie powiadamiają);
  - ✅ publikacja raportu naprawczego.

  Pasują subskrypcje organizacji-właściciela, projektu, grupy i samego incydentu. Jedna osoba dostaje jedno powiadomienie na zdarzenie, nawet przy kilku pasujących subskrypcjach; liczy się wtedy najsilniejszy kanał (e-mail od razu > raz dziennie > w aplikacji). Powiadomienia nie dostają: autor zmiany, konta wyłączone i niepotwierdzone, subskrypcje z progiem wyższym niż ważność incydentu.
- **R-SUB-3** ✅ E-maile trafiają do kolejki (`outbox_email`) w tej samej transakcji co powiadomienie. Wysyła je zadanie cykliczne (`for update skip locked`, więc kilka instancji nie wyśle wiadomości dwa razy). Nieudaną wysyłkę ponawia po 1 min, 5 min, 30 min i 2 h; po 5 próbach wiadomość dostaje status `FAILED`. Każdy e-mail ma link wypisu z losowym tokenem subskrypcji oraz nagłówki `List-Unsubscribe` i `List-Unsubscribe-Post` (wypis jednym kliknięciem, RFC 8058). `GET /unsubscribe` tylko pyta o potwierdzenie (skanery poczty otwierają linki); wypisuje `POST` bez logowania i bez tokenu CSRF.
- **R-SUB-4** ✅ Licznik nieprzeczytanych w nawigacji. Kliknięcie powiadomienia oznacza je jako przeczytane i prowadzi do incydentu; jest też „Oznacz wszystkie jako przeczytane”. Cudze powiadomienia i subskrypcje dają 404.
- **R-SUB-5** ✅ Powiadomienia **nie ujawniają** ukrytych szczegółów (R-INC-8) ani szkiców: e-mail zawiera tylko identyfikator, tytuł, organizację, ważność, status i link, a szkic nie tworzy powiadomień aż do publikacji. O publikacji raportu naprawczego i nowym wpisie osi czasu przy ukrytych szczegółach dowiaduje się tylko zespół organizacji.

## 11. Federacja: centrala i informatorzy (KM 8)

- **R-FED-1** ✅ Tryb `incydentariusz.mode` (`INCYDENTARIUSZ_MODE`): `CENTRAL` albo `INFORMANT` (domyślny). Decyduje o dostępności R-INC-12, o nazwie trybu w stopce i o wymaganiu klucza (R-FED-5). Wymianę danych między trybami opisuje R-FED-4.
- **R-FED-2** ✅ Rejestracja informatora w centrali. Wykonuje ją administrator, w tej kolejności:
  1. organizacja operatora;
  2. grupa `INF` w tej organizacji;
  3. informator z numerem `INF-NNNN` i tokenem `inf_…` (256 bitów, pokazywany raz; w bazie tylko SHA-256, z możliwością rotacji i unieważnienia).

  Nowy informator oczekuje na aktywację; administrator może go też zawiesić i wznowić. Token działa tylko u aktywnego. Adres instancji musi być adresem HTTPS. Rejestr istnieje tylko w trybie `CENTRAL`; u informatora jego strony dają 404.
- **R-FED-3** ✅ Numery `INF-0001`–`INF-0010` są zarezerwowane dla informatorów organizacji KDR (nadaje je tylko administrator). Pozostali dostają kolejne numery od `INF-0011`. Numer nigdy nie jest używany ponownie.
- **R-FED-11** ✅ **Organizację przypisuje do informatora administrator centrali.** Organizacja ma najwyżej jednego informatora.
  - Od przypisania numery jej incydentów nadaje tylko informator, więc centrala tylko przekazuje mu ich zgłoszenia (R-FED-8). Zespół widzi, że incydenty prowadzi inna instancja, ale nie która (R-ROLE-6).
  - Przypisać można tylko organizację bez incydentów w centrali, także szkiców; nie liczą się odebrane wcześniej od tego samego informatora. Inaczej numery nadane po obu stronach mogłyby się powtórzyć.
- **R-FED-4** ✅ Wymiana danych z centralą (`/api/federation/v1`). Każde połączenie rozpoczyna informator, więc działa także instancja lokalna, niedostępna z internetu:
  - ✅ **wysyłanie:** tylko dane publiczne (R-FED-7), przez outbox, idempotentnie po numerze rewizji (ta sama rewizja nic nie zmienia, starsza daje 409). Rewizję nadaje informator, gdy wysyłana treść się zmieni; to inny numer niż w historii zmian (R-INC-9);
  - ✅ **odczyt cudzych incydentów:** na bieżąco, zapytaniami do API centrali (R-FED-6);
  - ✅ **odbiór żądań utworzenia incydentu:** po nagłówku `Incydentariusz-Pending-Requests` w odpowiedzi centrali (R-FED-8);
  - ✅ szkice nigdy nie opuszczają instancji, w której powstały;
  - ✅ centrala przyjmuje incydenty tylko dla slugów przypisanych do danego informatora, a informator nie wysyła pozostałych;
  - ✅ **odebrany incydent jest w centrali tylko do odczytu**, także dla administratora. Wyjątkiem są decyzje o powiązaniach (R-INC-12). Zespół widzi, że incydent prowadzi inna instancja. Zdjęcie przypisania tego nie zmienia, a organizację można ponownie przypisać do tego samego informatora, dopóki centrala nie nada jej własnego numeru;
  - ✅ subskrybenci w centrali dostają powiadomienia o odebranych zmianach, ale nie o publikacjach starszych niż doba, np. przy pierwszej synchronizacji.
- **R-FED-5** ✅ Zaufanie wyłącznie do oficjalnej centrali właściciela:
  - oficjalna centrala ma adres `https://incydenty.koder95.pl` i jest to domyślny adres u informatora. O zaufaniu decyduje podpis, nie adres;
  - klucz główny Ed25519 trzymany offline podpisuje klucze robocze centrali;
  - klucz publiczny klucza głównego jest wbudowany w aplikację i żadne ustawienie go nie podmienia;
  - upoważnienie klucza roboczego ma termin ważności (najwyżej 398 dni), a nowsze unieważnia wszystkie starsze;
  - informator odrzuca dane niepodpisane, podpisane obcym, unieważnionym albo przeterminowanym kluczem, a także odpowiedź na inne pytanie. Centralę sprawdza, zanim wyśle jej token i dane; przeglądanie cudzych incydentów korzysta ze sprawdzenia sprzed najwyżej 5 minut;
  - klucze tworzy narzędzie `central-keys`, uruchamiane przez właściciela bez sieci (README).
  - Centrala bez ważnego klucza roboczego nie startuje w trybie `CENTRAL`.
- **R-FED-6** ✅ **Informator nie zapisuje w swojej bazie informacji o cudzych incydentach.** Pobiera je z centrali w chwili wyświetlania, pokazuje tylko do odczytu i oznacza źródłem (`INF-NNNN`, z zachowaniem R-ROLE-6). Gdy centrala nie odpowiada, własne incydenty działają normalnie, a w miejscu cudzych jest komunikat.
  - Cudze incydenty mają osobną zakładkę „Inne instancje” (`/incidents/central`) z filtrami i wyszukiwaniem, więc lista własnych nigdy nie czeka na centralę. Zakładka jest tylko u informatora połączonego z centralą.
  - Centrala oddaje tylko to, co widzi jej gość. Pomija incydenty, które prowadzi pytający, a ukrytych szczegółów nie podaje, także gdy inny informator je jej udostępnił.
  - Instancję prowadzącą i przyczynę braku połączenia widzi tylko administracja.
  - Zapytanie trwa najwyżej kilka sekund i jest ich naraz ograniczona liczba. Wpisany tekst trafia do centrali, o czym informuje formularz.
  - Obserwować cudzy incydent można tylko w centrali; powiadomienia u informatora dotyczą własnych.
- **R-FED-7** ✅ **Informator wysyła centrali tylko dane publiczne.**
  - Z incydentu o ukrytych szczegółach (R-INC-8) wychodzi tylko to, co widać publicznie. Centrala nie żąda ukrytych danych i nie dostaje informacji, że je pominięto.
  - Nie wychodzą też: autorzy, zależności projektów, zadania, bieżący stan luk, pliki załączników ani powiązania, których wskazana organizacja nie potwierdziła.
  - Informator może włączyć udostępnianie centrali ukrytych szczegółów (`INCYDENTARIUSZ_SHARE_HIDDEN_DETAILS`). Domyślnie jest wyłączone, a interfejs i dokumentacja je odradzają. Udostępnione szczegóły idą z flagą ukrycia, są chronione w centrali tak samo jak lokalnie i nie trafiają do innych informatorów.
  - Ukrycie szczegółów już wysłanego incydentu wysyła nową rewizję bez nich. Centrala usuwa je wtedy także z historii zmian.
- **R-FED-8** ✅ **Incydent organizacji przypisanej do informatora można zgłosić w centrali.** Numer nadaje informator:
  1. centrala zapisuje żądanie utworzenia, bez numeru, w stanie „oczekuje”;
  2. przy najbliższej synchronizacji informator dostaje w odpowiedzi nagłówek z informacją, że czekają na niego żądania;
  3. informator pobiera je z osobnego punktu końcowego, tworzy incydent, nadaje identyfikator (R-ID-3) i odsyła go centrali albo odmawia z podaniem przyczyny.

  Zgłasza osoba, która ma w tej organizacji w centrali co najmniej rolę zgłaszającą. Stan żądania, przyczynę odmowy, a po przyjęciu numer pokazuje strona „Przekazane zgłoszenia” (`/incidents/requests`), dostępna dla zespołu organizacji. Zespół nie dowiaduje się, która instancja je odbiera (R-ROLE-6).
  - U informatora powstaje **szkic** z oznaczeniem „Zgłoszono w centrali”. Publikuje go zespół u informatora, a do centrali wraca on zwykłą synchronizacją. Centrala nie podaje, kto złożył zgłoszenie.
  - Centrala usuwa treść i tytuł żądania zaraz po jego przyjęciu. Zostają numer, stan, osoba zgłaszająca i daty.
  - Zgłoszenie może wycofać osoba, która je złożyła, albo analityk, dopóki informator go nie pobrał. Później szkic mógł już powstać.
  - Odmowa zostawia treść, więc zgłoszenie można poprawić i wysłać ponownie albo usunąć. Gdy przyczyną jest grupa, informator podaje dostępne grupy, a centrala dopisuje brakujące do wyboru.
  - Projekt, kategoria i dodatkowy podmiot nieznane u informatora są pomijane, a osoba zgłaszająca widzi, które.
  - Zdjęcie przypisania organizacji odrzuca żądania, których nikt nie pobrał. Pobrane kończy ten informator, który je pobrał.

  Informator synchronizuje się cyklicznie także wtedy, gdy nie ma nic do wysłania. Ponownie pobrane żądanie daje ten sam identyfikator i nie tworzy drugiego incydentu. Informator widzi tylko żądania swoich organizacji.
- **R-FED-10** ✅ **Decyzje o powiązaniach (R-INC-12) zapadają w centrali.** Dla incydentu wysłanego do centrali informator pobiera je przy synchronizacji i stosuje u siebie: ukrycie, zerwanie i potwierdzenie. Wniosek organizacji o ukrycie wysyła do centrali. Potwierdzenia nie można wtedy wycofać także u informatora.
  - Do centrali trafiają tylko powiązania potwierdzone u informatora. Jeśli wskazaną organizację prowadzi ten sam informator, potwierdzenie obowiązuje od razu; w pozostałych przypadkach czeka na potwierdzenie w centrali. Odrzucenie w centrali też wraca do informatora.
  - Powiązanie z organizacją, której centrala nie zna, zostaje tylko u informatora.
- **R-FED-9** ✅ **Centrala wie o załącznikach tylko tyle, że incydent ma co najmniej jeden.** Nie dostaje plików, ich nazw, typów, rozmiarów ani liczby.
  - Informator wysyła tę informację tylko wtedy, gdy włączy jej udostępnianie (`INCYDENTARIUSZ_SHARE_ATTACHMENTS`). Domyślnie jest wyłączone.
  - Centrala pokazuje wtedy zespołowi organizacji taki sam przycisk „Załączniki” jak u informatora (R-INC-11), ale przekierowujący do panelu informatora z załącznikami tego incydentu. Dostęp do pliku sprawdza informator, według własnych kont i uprawnień.
  - Przekierowanie prowadzi wyłącznie pod adres instancji zapisany w rejestrze informatorów. Gdy instancja jest lokalna, odnośnik działa tylko w jej sieci.

## 12. Interfejs

- **R-UI-1** ✅ Renderowanie po stronie serwera (Mustache). Styl w rodzaju HeroUI na Tailwind CSS v4: zaokrąglone karty, chipy, tryb jasny i ciemny. Bez frameworka JS.
- **R-UI-2** ✅ Responsywność: 375, 768 i 1280 px. Na wąskich ekranach tabele zamieniają się w karty.
- **R-UI-3** ✅ Interfejs i komunikaty są **po polsku**, w języku neutralnym płciowo (np. „zakładasz”, nie „zakładałeś”).
- **R-UI-4** ✅ Dostępność: etykiety pól, `aria-*` dla sekcji i komunikatów, link „Przejdź do treści”.
- **R-UI-5** ✅ Strony błędów 403, 404 i 500 w stylu serwisu.
- **R-UI-7** ✅ Zakładki incydentu bez treści dla oglądającego nie są pokazywane: „CVE / CWE” tylko dla zespołu prowadzącego naprawę albo gdy opublikowany raport zawiera wpisy, „Raport naprawczy” tylko dla zespołu albo po publikacji. Adres ukrytej zakładki przekierowuje na przegląd incydentu, a gdy zostaje sam „Przegląd”, pasek zakładek znika.
- **R-UI-6** ✅ Kanał Atom `/feeds/incidents.atom` i JSON API `/api/v1/incidents` (lista) oraz `/api/v1/incidents/{id}` (szczegóły), tylko do odczytu, z poszanowaniem R-INC-8 i R-ROLE-2.
  - **Zawsze pokazują widok gościa**, także osobie zalogowanej: szkic daje 404, a ukryte szczegóły wyglądają jak brak treści, bez informacji o ukryciu.
  - Nie zawierają autorów, historii zmian, oznaczeń informatorów (R-ROLE-6) ani CVE/CWE spoza opublikowanego raportu (R-VULN-4).
  - Filtry są te same co na liście incydentów. Niepoprawna wartość daje 400, a nie listę bez filtra.
  - Kanał ma 50 ostatnio zmienionych incydentów, bez opisu i diagnozy, i obsługuje `ETag`. Lista incydentów prowadzi do kanału z wybranymi filtrami.
  - Markdown jest zwracany jako sanityzowany HTML.

## 13. Bezpieczeństwo (przekrojowo)

- **R-SEC-1** ✅ CSRF w każdym formularzu POST.
- **R-SEC-2** ✅ Nagłówki:
  - CSP: `default-src 'self'`, bez skryptów inline;
  - `X-Content-Type-Options`, `Referrer-Policy`, `frame-ancestors 'none'`.

  Skrypty JS tylko jako pliki statyczne.
- **R-SEC-3** ✅ Sekrety tylko w zmiennych środowiskowych, nigdy w repozytorium. `.env` jest w `.gitignore`.
- **R-SEC-4** ✅ Tokeny, które dają dostęp (aktywacja konta, nowe hasło, kody zapasowe, informatorzy), są przechowywane jako skrót i porównywane bez zdradzania, czy istnieją. Wyjątek: token wypisu (R-SUB-3) jest w bazie jawny, bo trafia do każdego e-maila, a pozwala tylko zrezygnować z jednej subskrypcji. Sekret TOTP (R-AUTH-12) musi dać się odczytać, więc jest zaszyfrowany kluczem spoza bazy.
- **R-SEC-5** ✅ Treść od użytkowników jest zawsze escapowana albo sanityzowana (R-INC-5). Żaden szablon nie wstawia niesanityzowanego HTML.

## 14. Prawo i prywatność

Przepisy i obowiązki prowadzących instancję opisuje [PRAWO.md](PRAWO.md).

- **R-LAW-1** ✅ **Dane operatora** (nazwa, e-mail, opcjonalnie adres, NIP, rejestr, inspektor ochrony danych, dostawcy hostingu i poczty) podaje konfiguracja `INCYDENTARIUSZ_LEGAL_*`. Są w stopce i w dokumentach. W profilu `prod` bez nazwy i e-maila operatora **nie działa rejestracja**, a administrator widzi, co uzupełnić; reszta serwisu działa.
- **R-LAW-2** ✅ **Strony prawne** są publiczne: polityka prywatności (`/privacy`), regulamin (`/terms`), kontakt (`/contact`), dostępność (`/accessibility`). Prowadzący może zastąpić teksty własnymi plikami Markdown (`INCYDENTARIUSZ_LEGAL_DIR`). Banera cookies nie ma, bo serwis zapisuje tylko to, co niezbędne: cookie sesji i motyw po jego przełączeniu.
- **R-LAW-3** ✅ **Regulamin.** Rejestracja wymaga oświadczenia o wieku (co najmniej 16 lat) i akceptacji regulaminu; zapisuje się wersja i czas. Gdy wersja się zmieni, zalogowana osoba przed dalszym przeglądaniem akceptuje nową. Bez akceptacji może czytać dokumenty, pobrać dane i usunąć konto. Administratora to nie dotyczy.
- **R-LAW-4** ✅ **„Twoje dane”** (`/account/data`):
  - pobranie danych konta jako JSON, bez haseł, sekretów i cudzych danych;
  - zmiana nazwy; zmiana adresu po haśle i potwierdzeniu linkiem z nowej skrzynki, z wiadomością na dotychczasową;
  - **usunięcie konta** po haśle i kodzie, jeśli jest włączony. Znikają dane osobowe, członkostwa, subskrypcje, powiadomienia, przypisania i metody logowania. Wpisy zostają w organizacji z podpisem „Konto usunięte”, a sesje się kończą;
  - nie można usunąć ostatniego zarządcy organizacji ani administratora. Inne konta może usunąć także administrator, na wniosek.
- **R-LAW-5** ✅ **Okresy przechowywania** pilnuje codzienne zadanie: konto bez potwierdzonego adresu 7 dni, wygasłe linki 1 dzień, e-maile w kolejce 30 dni, powiadomienia 12 miesięcy. Zgłoszenia treści znikają 3 lata po decyzji. Te same stałe wypełniają tekst polityki prywatności.
- **R-LAW-6** ✅ **Zgłoszenie treści** (`/report`) może wysłać każda osoba, bez konta: adres strony w serwisie, powód, uzasadnienie, podpis, e-mail i oświadczenie o dobrej wierze. Bez podpisu i adresu można zgłosić tylko seksualne wykorzystywanie dziecka.
  - Limit: 10 zgłoszeń z adresu IP na godzinę. Odpowiedź nie zdradza, czy pod adresem jest coś niepublicznego.
  - Zgłoszenia rozpatruje administrator (`/admin/reports`): blokuje incydent, zapisuje inne działania albo odrzuca zgłoszenie. Decyzja wymaga uzasadnienia.
  - Osoba zgłaszająca dostaje e-mailem potwierdzenie i decyzję. O działaniach dowiadują się zarządcy organizacji i autor, ale nie kto zgłosił. Każda decyzja ma pouczenie o odwołaniu.
- **R-LAW-7** ✅ **Moderacja incydentu** przez administratora, zawsze z uzasadnieniem dla zespołu:
  - **Blokada** opublikowanego incydentu. Widzi go wtedy tylko zespół organizacji, z powodem. Dla pozostałych pod adresem jest 404, a incydentu nie ma w listach, wyszukiwarce, statystykach, API, Atom, powiązaniach i powiadomieniach. Blokadę można zdjąć.
  - W centrali blokada dotyczy jej kopii i trwa po kolejnych rewizjach od informatora. U informatora wstrzymuje wysyłanie do centrali.
  - **Usunięcie treści** wskazanych pól z incydentu i całej historii zmian. Historia pokazuje zespołowi, które pola wyczyszczono, ale nie ich treść.

- **R-LAW-8** ✅ **Dostępność.** Interfejs spełnia WCAG 2.1 na poziomie AA w obu motywach:
  - tekst ma kontrast co najmniej 4,5:1, a obramowania pól 3:1. Do tekstu w kolorze służą odcienie `*-ink` z `app.css`, a nie kolory tła;
  - wszystko działa z klawiatury, z widocznym fokusem;
  - pola i przyciski mają nazwy dla czytników ekranu;
  - przy szerokości 320 px strona nie przewija się w poziomie. Wyjątkiem są szerokie tabele, przewijane we własnym polu.

## 15. Wymagania techniczne

- **R-TECH-1** ✅ Java 21, Spring Boot 4.2, Spring Security 7.2, PostgreSQL 17, Liquibase, Docker.
- **R-TECH-2** ✅ Moduły Maven:
  - `pl.koder95:incydentariusz` (katalog `incydentariusz-core`): **tylko logika**, bez zależności od warstwy web;
  - `incydentariusz-web`: kontrolery, szablony, bezpieczeństwo;
  - `incydentariusz-starter`: uruchamialna aplikacja.

  Granice pilnuje `maven-enforcer-plugin` i test ArchUnit.
- **R-TECH-3** ✅ Schemat bazy wyłącznie z Liquibase (`ddl-auto: validate`). Po jednym pliku zmian na etap w `db/changelog/changes/NNN-nazwa.yaml`. **Zmian już wykonanych się nie edytuje**, bo zmienia to sumę kontrolną; każda poprawka to nowy changeset.
- **R-TECH-4** ✅ Testy:
  - jednostkowe (`*Test`);
  - integracyjne na Testcontainers (`*IT`, pomijane bez Dockera);
  - stron w MockMvc (`PagesIT`).

  Każda nowa reguła dostępu ma test przypadku dozwolonego i zabronionego.
- **R-TECH-5** ✅ Formatowanie google-java-format (Spotless); CI uruchamia `./mvnw -B verify` i build obrazu Dockera. Tag `vX.Y.Z`, zgodny z wersją w `pom.xml`, publikuje obraz w `ghcr.io/koder95/incydentariusz` i tworzy wydanie na GitHubie.
- **R-TECH-6** ✅ Licencja Apache 2.0 (`LICENSE`, `NOTICE`).

## 16. Kamienie milowe

| KM | Zakres | Stan |
|---|---|---|
| 1 | Szkielet, Docker, CI | ✅ |
| 2 | Design system, makiety wszystkich widoków | ✅ |
| 3 | Model danych, organizacje, grupy, zastrzeżone slugi, generator ID, incydenty, wyszukiwanie | ✅ |
| 4 | Konta, role w organizacjach, rejestracja, limity logowania, WebAuthn właściciela, ukrywanie szczegółów | ✅ |
| 5 | Subskrypcje, powiadomienia, e-mail (outbox, digest) | ✅ |
| 6 | Katalogi CVE/CWE, podpinanie do incydentów, raporty naprawcze | ✅ |
| 7 | ✅ oś czasu, IoC i źródła, ✅ powiązania, ✅ historia zmian, ✅ Atom/API, ✅ panel administracyjny, ✅ etap określania słabości, ✅ zastrzeżone zależności projektów, ✅ załączniki, ✅ zadania zespołu | ✅ |
| 8 | Federacja: ✅ tryby, ✅ informatorzy, ✅ podpisy Ed25519, ✅ wysyłanie do centrali, ✅ cudze incydenty na żywo, ✅ zgłaszanie w centrali | ✅ |

## 17. Kryteria akceptacji (scenariusze końcowe)

1. Rejestracja → potwierdzenie linkiem z Mailpit → zarządca dodaje konto do zespołu → konto zgłasza szkic → analityk publikuje → incydent jest publiczny.
2. Analityk ukrywa szczegóły opublikowanego incydentu. Gość widzi tylko nagłówek i podsumowanie, a wyszukanie słowa z opisu nie zwraca incydentu.
3. Właściciel serwisu po haśle nie ma uprawnień do czasu potwierdzenia kluczem dostępu.
4. (KM 5) Subskrybent organizacji dostaje powiadomienie w aplikacji i e-mail po publikacji incydentu jej projektu.
5. (KM 6) CVE z NVD z podpowiedzianym CWE → `REMEDIATED` z wersją → incydent `RESOLVED` → publikacja raportu. Przy wpisie `SUSPECTED` publikacja jest odrzucana.
6. (KM 7) Analityk próbuje przenieść opublikowany incydent do „W analizie” bez CWE i dostaje odmowę. Po podpięciu ogólnego CWE-20 przejście się udaje. Zależność projektu z podpiętym CVE widzi analityk organizacji, a gość i członek innej organizacji nie znajdą jej ani na stronach, ani w katalogu `/cve`.
7. (KM 8) Incydent organizacji przypisanej do informatora trafia do centrali pod tym samym ID. Szczegóły ukryte u informatora nie docierają do centrali. Incydent tej organizacji zgłoszony w centrali dostaje numer od informatora. Instancja z obcym kluczem centrali jest odrzucana.
8. (KM 7) Zarządca tworzy zadanie „Analiza” z krokiem zmieniającym status na „W analizie” i przypisuje dwie osoby z rolą analityka. Jedna odhacza krok bez podpiętego CWE i dostaje odmowę, a po podpięciu CWE status się zmienia. Druga widzi krok jako odhaczony, a w jej widoku „Moje zadania” już go nie ma. Analityk bez przypisania nie może go odhaczyć, a gość nie widzi checklisty.
9. Osoba, która nie pamięta hasła, ustawia nowe linkiem z e-maila, a jej otwarte sesje się kończą. Włącza weryfikację kodem i od tej pory po samym haśle nie widzi szkiców ani ustawień, dopóki nie poda kodu z aplikacji albo kodu zapasowego.
10. Osoba zakłada konto po akceptacji regulaminu, pobiera swoje dane i usuwa konto. Jej adresu i nazwy nie ma już nigdzie w bazie, a jej wpisy zostają w organizacji bez podpisu.
11. Osoba bez konta zgłasza incydent z danymi osobowymi. Administrator blokuje go z uzasadnieniem, a zgłaszająca osoba i zarządcy organizacji dostają decyzję. Gość widzi pod adresem 404, a zespół powód. Po usunięciu opisu, także z historii, administrator zdejmuje blokadę.
