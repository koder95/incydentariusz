# Plan dokończenia projektu

Plan prowadzi od stanu po KM 6 do wydania 1.0. **Co** serwis ma robić, określają [WYMAGANIA](WYMAGANIA.md); tu jest tylko kolejność prac, luki i decyzje do podjęcia. Plik można usunąć po wydaniu 1.0.

Stan na 24.12.2026: KM 1–8 są zrobione. Do wydania 1.0 zostaje sekcja 5; wcześniejsze sekcje opisują wykonane prace.

## 1. Luki w tym, co ma już stan ✅

Porównanie wymagań z kodem pokazało rzeczy, których brakuje mimo oznaczenia ✅. Bez pierwszej z nich nie da się używać serwisu poza danymi demonstracyjnymi.

| Wymaganie | Czego brakuje |
|---|---|
| R-ORG-1, R-ROLE-4 | Organizacji ani projektu nie da się założyć ani edytować w interfejsie. `OrganizationService.create` i `createProject` wywołuje tylko `DemoDataInitializer`. Nie ma też nadawania znacznika weryfikacji. |
| R-ORG-2 | Formularz zastrzegania slugów to makieta (`data-mock`), choć `ReservedSlugService` jest gotowy. |
| R-ROLE-5 | Panel pokazuje konta zablokowane, ale nie pozwala konta wyłączyć ani włączyć. |
| R-INC-6 | Lista filtruje tylko po ważności, statusie i organizacji. Brakuje grupy, projektu, kategorii i zakresu dat (`IncidentQuery` je obsługuje) oraz przejścia na kolejne strony: widać najwyżej 50 pozycji. |
| R-SUB-5 | Publikacja raportu naprawczego powiadamia także osoby spoza organizacji, gdy szczegóły są ukryte. Zdradza więc istnienie raportu, który R-INC-8 każe ukryć. |
| R-VULN-1 | Przy `INCYDENTARIUSZ_CATALOG_ONLINE=false` katalog CWE jest pusty i nie da się go uzupełnić ręcznie. Po wdrożeniu R-VULN-7 taka instancja nie mogłaby rozpocząć analizy żadnego incydentu. |
| R-SEC-4 | Token wypisu jest w bazie jawny, a wymaganie mówi o skrócie. |

Wszystko z tej tabeli i katalog CVE domyka PR 7.1, poza R-VULN-1, które trafia do 7.2.

Publiczny katalog `/cve` pokazuje też **każde** CVE z lokalnej bazy, również podpięte tylko do szkicu. Po wdrożeniu zależności (KM 7) zdradzałby, z jakich podatnych bibliotek korzystają organizacje, czyli łamałby R-DEP-3.

## 2. Decyzje właściciela projektu

Podjęte:

| # | Decyzja | Wymaganie | Dotyczy |
|---|---|---|---|
| D1 | Organizację zakłada każde konto z potwierdzonym adresem. Znacznik weryfikacji nadaje administrator. | R-ORG-5 | 7.1 |
| D2 | Przy ukrytych szczegółach powiadomienia o raporcie i osi czasu dostaje tylko zespół organizacji. | R-SUB-5 | 7.1, 7.3 |
| D3 | Publiczny katalog CVE pokazuje tylko wpisy z opublikowanych raportów incydentów o jawnych szczegółach. | R-VULN-8 | 7.1 |
| D4 | Token wypisu zostaje w bazie jawny; zmienione jest wymaganie. | R-SEC-4 | 7.1 |
| D5 | Ponowne otwarcie odrzuconego incydentu wymaga CWE, tak samo jak wyjście z `PUBLISHED`. Przyjęte według rekomendacji. | R-VULN-7 | 7.2 |
| D6 | Źródła mają etykietę i adres `https`; edytuje je osoba, która może edytować incydent. Przyjęte według rekomendacji. | R-DIAG-4 | 7.3 |
| D7 | Załączniki leżą na podpiętym wolumenie, z panelem do przeglądania i pobierania. Centrala wie tylko, że jest co najmniej jeden, i przyciskiem „Załączniki” przekierowuje do panelu informatora. | R-INC-11, R-FED-9 | 7.7, 8.3 |
| D13 | Zadanie to checklista czynności danej roli, wspólna dla wszystkich incydentów organizacji. Może mieć kilka przypisanych osób, a odhaczanie może wyzwalać np. zmianę statusu. | R-TASK-1–4 | 7.8 |
| D14 | Przypisane osoby mają jedną wspólną checklistę incydentu. Swoje nieodhaczone kroki widzą razem w „Moje zadania”. | R-TASK-2, R-TASK-5 | 7.8 |
| D8 | Informator wysyła centrali tylko dane publiczne. Ukryte szczegóły może udostępnić z własnej woli, ale jest to odradzane i domyślnie wyłączone. | R-FED-7 | 8.3, 8.4 |
| D9 | W centrali można zgłosić incydent organizacji przypisanej do informatora. Numer nadaje informator. | R-FED-8 | 8.5 |
| D11 | Informator nie zapisuje cudzych incydentów w swojej bazie, tylko na bieżąco pyta API centrali. | R-FED-6 | 8.4 |
| D12 | O żądaniach utworzenia incydentu informator dowiaduje się z nagłówka odpowiedzi podczas synchronizacji i sam je pobiera. Centrala nigdy nie łączy się z informatorem. | R-FED-4, R-FED-8 | 8.3, 8.5 |
| D15 | O powiązaniach incydentu z obcą organizacją rozstrzyga centrala: potwierdza, ukrywa albo zrywa. Potwierdzonego organizacja nie odrzuci, ale może wnioskować o ukrycie. | R-INC-12, R-FED-10 | 7.4, 8.3 |
| D16 | Klucz roboczy centrali unieważnia się przez wydanie nowego: informator odrzuca upoważnienie starsze od ostatnio widzianego. Przyjęte dla prostoty zamiast osobnej listy unieważnień. | R-FED-5 | 8.1, 8.3 |
| D17 | Do informatora można przypisać tylko organizację bez incydentów w centrali, żeby numery się nie powtórzyły. Przyjęte dla bezpieczeństwa numeracji. | R-FED-11 | 8.2 |
| D18 | Do centrali nie trafiają powiązania, których wskazana organizacja nie potwierdziła, bo nie są publiczne. Przyjęte zgodnie z D8. | R-FED-7, R-FED-10 | 8.3 |
| D19 | Incydent odebrany od informatora jest w centrali tylko do odczytu, także dla administratora. Przyjęte, żeby kolejna rewizja nie nadpisała zmian z centrali. | R-FED-4 | 8.3 |
| D20 | Rodzaj danych, które wyciekły, należy do szczegółów incydentu, więc znika razem z nimi, gdy zespół je ukryje. Nie jest obowiązkowy. Słownik kategorii edytuje tylko administrator. | R-INC-13, R-INC-14 | poza etapami |
| D10 | Ze zgłoszenia złożonego w centrali powstaje u informatora szkic. Centrala trzyma treść żądania tylko do jego przyjęcia; potem zostaje numer i stan. Przyjęte zgodnie z rekomendacją. | R-FED-8 | 8.5 |
| D21 | Żądania pobranego przez informatora nie można wycofać, bo szkic mógł już powstać. Centrala nie podaje informatorowi, kto je złożył. | R-FED-8 | 8.5 |

Otwartych pytań nie ma.

**Klucz główny Ed25519** jest już wygenerowany przez właściciela, a jego część publiczna wbudowana w aplikację. Testy używają osobnych kluczy testowych.

## 3. Kamień milowy 7

Każdy punkt to osobny PR na gałęzi `feature/etap-7-…`. Rozmiar (S, M, L) jest względny.

### 7.1 Domknięcie luk (L) ✅
- Zakładanie i edycja organizacji i projektów, znacznik weryfikacji.
- Panel: zastrzeganie i zwalnianie slugów, wyłączanie i włączanie kont. Nie można wyłączyć własnego konta ani właściciela serwisu.
- Brakujące filtry i stronicowanie listy incydentów.
- Powiadomienia według D2, katalog CVE według D3 (lista, strona wpisu, podpowiedzi, liczniki).
- **Gotowe, gdy** na pustej bazie, bez danych demo, da się przejść od rejestracji do opublikowanego incydentu (scenariusz 1).

### 7.2 Etap określania słabości, R-VULN-7 (M) ✅
- Reguła w `IncidentService.changeStatus`, blokada odpięcia ostatniego CWE w `RemediationService.unlink`. Obie operacje blokują wiersz incydentu, żeby równoległe żądania nie ominęły reguły.
- `RemediationService` zależy już od `IncidentService`, więc sprawdzenie CWE idzie przez repozytorium, bez cyklu między serwisami.
- Startowy zestaw ogólnych CWE w nowym changesecie, z datą importu, która nie wstrzyma pełnego importu z MITRE.
- Dane demo i testy zmieniają dziś status bez CWE: trzeba je dostosować.
- **Gotowe, gdy** przechodzi pierwsza część scenariusza 6, także bez dostępu do sieci.

### 7.3 Oś czasu, IoC i źródła, R-DIAG-1, R-DIAG-2, R-DIAG-4, R-DIAG-5, R-SUB-2 (L) ✅
- Tabele `timeline_entry`, `incident_ioc`, `incident_reference` i edycja na stronie incydentu.
- Walidacja i normalizacja IoC według typu. Wartości typu URL i domena wyświetlane jako tekst, nigdy jako link.
- Zdarzenie nowego wpisu osi czasu → powiadomienia, według D2.
- **Gotowe, gdy** test potwierdza brak tych danych w odpowiedzi HTTP przy ukrytych szczegółach.

### 7.4 Historia zmian i powiązania, R-INC-9, R-INC-10, R-DIAG-3 (L) ✅
- `incident_revision` ze snapshotem. Zapis formularza (ukrycie i treść) staje się jedną operacją, więc jeden zapis daje jedną rewizję.
- `incident_affected`, wyszukiwanie `?ioc=` i powiązane incydenty.
- Szablon pokazuje dziś „Powiązane incydenty” i „Historię zmian” także przy ukrytych szczegółach. Obie sekcje muszą znikać, a wspólne IoC liczą się tylko z incydentów o szczegółach widocznych dla oglądającego.
- **Gotowe, gdy** szukanie po IoC nie zwraca osobie z zewnątrz incydentu o ukrytych szczegółach.

### 7.5 Zależności projektów, R-DEP-1–3 (L) ✅
- Tabele `project_dependency` i `dependency_vulnerability`, reguła `canManageDependencies` w `AccessPolicy`.
- Strona `/projects/{org}/{slug}/dependencies`. W konfiguracji bezpieczeństwa jej reguła musi stać **przed** publicznym `/projects/**`.
- Podpowiedź zależności przy podpinaniu CVE do incydentu; odświeżanie CVE z NVD obejmuje też wpisy zależności.
- **Gotowe, gdy** przechodzi druga część scenariusza 6: gość, czytelnik, zgłaszający i członek innej organizacji nie znajdą zależności w żadnym kanale z R-DEP-3.

### 7.6 Atom i API, R-UI-6 (M) ✅
- `/api/v1/incidents` (lista, szczegóły) i `/feeds/incidents.atom`, tylko `GET`. Dziś każdy nieznany adres wymaga logowania, więc potrzebne są osobne reguły.
- Osobne typy odpowiedzi budowane z danych po usunięciu ukrytej treści.
- **Gotowe, gdy** szkic daje 404, a ukryte pola nie występują w JSON ani w Atomie.

### 7.7 Załączniki, R-INC-11 (L) ✅
- Katalog na wolumenie ze zmiennej `INCYDENTARIUSZ_ATTACHMENTS_DIR`, wolumen w `compose.yaml` i prawa zapisu dla użytkownika `app` w obrazie. Brak możliwości zapisu zatrzymuje start z czytelnym komunikatem.
- Nazwa na dysku jest losowa i nie pochodzi od użytkownika. Plik bez wpisu w bazie (przerwany zapis) usuwa zadanie cykliczne.
- Panel załączników organizacji (`/orgs/{slug}/attachments`): lista z wyszukiwaniem, filtr po incydencie i pobieranie. Przycisk „Załączniki” na stronie incydentu otwiera panel z tym filtrem. Adres musi być chroniony **przed** publicznym `/orgs/**`.
- Pobieranie zawsze jako `attachment` z `nosniff`; dostęp przez `AccessPolicy`.
- Usunięcie szkicu usuwa też jego pliki.
- **Gotowe, gdy** osoba spoza zespołu nie pobierze pliku ani nie dowie się o jego istnieniu, a załączniki przetrwają ponowne utworzenie kontenera.

### 7.8 Zadania zespołu, R-TASK-1–5 (L) ✅
- Tabele zadań, kroków, przypisań i odhaczeń (z treścią kroku, osobą i czasem). Reguły `canManageTasks` i `canCheckTask` w `AccessPolicy`.
- Zakładka „Zadania” w panelu organizacji i sekcja checklist na stronie incydentu, obie poza publicznym `/orgs/**` i publicznym modelem incydentu.
- Akcje wywołują istniejące `IncidentService.changeStatus` i `RemediationService.publish`, bez osobnej ścieżki zmiany statusu. Odhaczenie i akcja to jedna transakcja z blokadą incydentu, więc równoczesne kliknięcia nie wykonają akcji dwa razy.
- Widok `/account/tasks` ze stronicowaniem, jednym zapytaniem ograniczonym do przypisań i bieżących ról osoby. Odhaczanie używa tej samej operacji co strona incydentu.
- Zmiana składu zespołu w `MembershipService` usuwa nieważne przypisania.
- **Gotowe, gdy** przechodzi scenariusz 8, a testy potwierdzają, że spóźnione lub ponowne odhaczenie nie otwiera zakończonego incydentu, a „Moje zadania” nie pokazują cudzych przypisań ani incydentów organizacji, z której osobę usunięto.

**Kolejność:** 7.1 → 7.2 → 7.3 → 7.4 → 7.6. PR 7.5 wymaga 7.1 (katalog CVE), a 7.7 nie zależy od innych, więc oba mogą iść równolegle z resztą. PR 7.8 wymaga reguły CWE z 7.2.

## 4. Kamień milowy 8

### 8.1 Tryby i klucze, R-FED-1, R-FED-5 (L) ✅
- `incydentariusz.mode`, domyślnie `INFORMANT`: istniejące instalacje bez kluczy muszą dalej startować.
- Podpisy Ed25519 z JDK, bez nowej biblioteki. Klucze robocze z terminem ważności; nowsze upoważnienie unieważnia starsze (D16), więc nie ma osobnej listy.
- Narzędzie offline do generowania klucza głównego i podpisywania kluczy roboczych.
- Klucza publicznego nie da się podmienić konfiguracją; klucz testowy istnieje tylko w kodzie testów.
- **Gotowe, gdy** centrala bez ważnego klucza nie startuje, a dane z kluczem obcym, unieważnionym albo przeterminowanym są odrzucane.

### 8.2 Rejestr informatorów, R-FED-2, R-FED-3, R-FED-11, R-ORG-4 (L) ✅
- Kreator, przypisanie organizacji, zawieszanie, rotacja i unieważnianie tokenu.
- Numery od `INF-0011` nadawane atomowo, pula `INF-0001`–`0010` tylko dla KDR.
- Lokalne nadawanie numerów w centrali zablokowane dla organizacji przypisanych do informatora. Zgłaszanie ich incydentów w centrali dochodzi w 8.5.
- Dane z bazy zastępują makiety informatorów.
- **Gotowe, gdy** równoczesne rejestracje dostają różne numery bez luk, wycofany token nie działa, a incydentu przypisanej organizacji nie da się zgłosić w centrali.

### 8.3 Wysyłanie do centrali, R-FED-4, R-FED-7, R-FED-9, R-FED-10 (L) ✅
- Token sprawdza `InformantService.authenticate`. Przyjęcie incydentu podnosi licznik numerów centrali, żeby po zdjęciu przypisania numery się nie powtórzyły.
- Strona informatora pokazuje przekazane incydenty i czas ostatniej synchronizacji.
- Decyzje centrali o powiązaniach wracają do informatora w odpowiedzi na synchronizację, a wnioski organizacji o ukrycie idą do centrali.
- Osobny, bezstanowy łańcuch zabezpieczeń dla `/api/federation/v1` z tokenem `inf_…`.
- Odpowiedzi podpisuje `CentralSigner`, a sprawdza `CentralTrust`. Informator zapamiętuje w bazie najnowsze upoważnienie, bo od tego zależy unieważnianie. Podpis obejmuje też losową wartość z żądania, żeby nie dało się podsunąć starej odpowiedzi.
- Outbox `central_outbox` oznaczają wyzwalacze w bazie, więc żadna droga edycji go nie ominie. Własny numer rewizji, bo historia zmian z 7.4 nie obejmuje osi czasu, IoC, źródeł i raportu.
- Wysyłany jest tylko opublikowany raport naprawczy, nie bieżący stan luk. Zależności, zadania i pliki załączników nie wychodzą z instancji.
- Opcjonalna informacja, że incydent ma załączniki (R-FED-9): jedna wartość tak/nie, wysyłana ponownie po dodaniu pierwszego i usunięciu ostatniego. Adres panelu centrala składa sama z adresu instancji w rejestrze i identyfikatora incydentu, więc wysłane dane nie skierują nikogo na obcą stronę.
- Treść do wysłania powstaje z tych samych danych publicznych co API z 7.6. Udostępnianie ukrytych szczegółów to osobne ustawienie, domyślnie wyłączone, z ostrzeżeniem w panelu.
- Cykliczna synchronizacja także przy pustej kolejce, żeby informator dowiedział się o czekających żądaniach (8.5).
- Ukrycie szczegółów po wysłaniu usuwa je w centrali, także z historii zmian.
- **Gotowe, gdy** ponowiona rewizja nic nie zmienia, starsza daje 409, a obcy slug i szkic są odrzucane. Test potwierdza, że żądanie z domyślnymi ustawieniami nie zawiera ukrytej treści ani informacji o jej pominięciu.

### 8.4 Cudze incydenty na żywo, R-FED-6 (M) ✅
- Klient API centrali u informatora: lista, wyszukiwanie i szczegóły. Bez tabel, kursora i kopii w bazie.
- Odpowiedzi są podpisane i sprawdzane według R-FED-5. Treść z centrali jest sanityzowana tak samo jak lokalna.
- Krótki limit czasu i komunikat, gdy centrala nie odpowiada. Własne incydenty nie mogą na nią czekać.
- Własne incydenty są też w centrali, więc wyniki z niej pomijają organizacje tego informatora.
- Skutek uboczny: subskrypcje i powiadomienia u informatora obejmują tylko własne incydenty. Cudze obserwuje się w centrali.
- **Gotowe, gdy** test potwierdza, że przeglądanie cudzych incydentów nic nie zapisuje w bazie, a szczegóły udostępnione centrali jako ukryte nie trafiają do innych informatorów.

### 8.5 Zgłaszanie w centrali, R-FED-8 (M) ✅
- Tabela żądań w centrali ze stanami: oczekuje, przyjęte (z numerem), odrzucone (z przyczyną). Zgłaszająca osoba widzi stan i może wycofać żądanie, dopóki informator go nie pobrał (D21).
- Nagłówek `Incydentariusz-Pending-Requests` z liczbą żądań w odpowiedziach dla informatora, punkt końcowy do ich pobrania i drugi do odesłania wyniku.
- Informator zapisuje numer żądania razem z incydentem w jednej transakcji, więc zgubiona odpowiedź nie tworzy duplikatu.
- Zgłaszać może osoba z rolą co najmniej zgłaszającej w tej organizacji w centrali.
- **Gotowe, gdy** działa to z informatorem niedostępnym z sieci centrali, ponowne pobranie daje ten sam numer, a cudzych żądań nie da się odczytać.

### 8.6 Panel synchronizacji i test całości (M) ✅
- ✅ (zrobione w 8.3) Prawdziwy stan i kolejka w `/admin/sync`, „Synchronizuj teraz”.
- Usunięta obsługa `data-mock` (`MockData` usunięto w 8.3).
- Test dwóch instancji z osobnymi bazami: `FederationIT`. Cały scenariusz 7, także informator odrzucający obcą centralę, sprawdza `acceptanceScenarioSeven`.
- **Gotowe, gdy** przechodzi scenariusz 7.

**Kolejność:** 8.1 i 8.2 równolegle, potem 8.3 → 8.4 → 8.5 → 8.6. PR 8.3 wymaga rewizji z 7.4 i publicznej postaci danych z 7.6.

## 5. Wydanie 1.0

1. Wszystkie osiem scenariuszy z sekcji 16 wymagań, przejście ręczne na obrazie Dockera w profilu `prod`.
2. Przegląd bezpieczeństwa: ukryte szczegóły i zależności we wszystkich kanałach, federacja, załączniki.
3. Sprawdzenie widoków na 375, 768 i 1280 px w obu motywach.
4. Migracja z bazy po KM 6 z danymi, nie tylko z pustej.
5. ✅ Instrukcja wdrożenia: HTTPS, kopia i odtworzenie bazy razem z wolumenem załączników, klucze centrali ([centrala](INSTRUKCJA-CENTRALI.md), [informator](INSTRUKCJA-INFORMATORA.md)). Potem wersja 1.0.0.

## 6. Zasady dla każdego PR

- Nowy changeset, od `011` wzwyż; numer ustala kolejność scalania.
- Test przypadku dozwolonego i zabronionego dla każdej reguły dostępu.
- Aktualizacja stanu w `WYMAGANIA.md`, a dla nowych zmiennych także README i `compose.yaml`.
- `./mvnw -B verify` z działającym Dockerem, bez testów „Skipped”.
