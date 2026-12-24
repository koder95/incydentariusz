# Instrukcja dla programistów

Dla osób, które łączą własny program z Incydentariuszem: czytają incydenty, wysyłają je z innego systemu albo piszą własnego informatora. Wdrożenie gotowej aplikacji opisują instrukcje [dla informatora](INSTRUKCJA-INFORMATORA.md) i [dla centrali](INSTRUKCJA-CENTRALI.md).

## 1. Wybierz sposób integracji

| Chcesz | Użyj |
|---|---|
| Pokazać incydenty na stronie, w SIEM albo w raporcie | [publicznego API](#2-odczyt-publiczne-api-i-atom), bez konta i tokenu |
| Dostawać informacje o nowych incydentach | kanału Atom |
| Prowadzić incydenty organizacji w gotowym programie | [gotowego informatora](INSTRUKCJA-INFORMATORA.md) |
| Wysyłać incydenty z własnego systemu (np. zgłoszeniowego) | [własnego informatora](#3-własny-informator) |

- **Centrala** to wspólny rejestr pod adresem <https://incydenty.koder95.pl>. **Informator** to instancja, która prowadzi incydenty swoich organizacji i nadaje im numery.
- Dane do centrali wysyła tylko zarejestrowany informator. Osobnego API do zapisu nie ma, także w gotowej aplikacji informatora. Nie ma też webhooków: o zmiany trzeba pytać.
- Centrala nigdy nie łączy się z informatorem. Twój program nie musi być dostępny z internetu.

## 2. Odczyt: publiczne API i Atom

Działają tak samo w centrali i u każdego informatora. Zawsze zwracają to, co widzi gość.

```bash
curl 'https://incydenty.koder95.pl/api/v1/incidents?org=firma&severity=HIGH&size=50'
curl 'https://incydenty.koder95.pl/api/v1/incidents/INC-FIRMA-WEB-2026-0001'
curl 'https://incydenty.koder95.pl/feeds/incidents.atom?org=firma'
```

Filtry, stronicowanie i formaty pól opisuje [README](../README.md#api-i-kanał-atom). Warto wiedzieć:

- Kanał Atom ma 50 ostatnio zmienionych incydentów i nagłówek `ETag`. Wysyłaj `If-None-Match`, a przy braku zmian dostaniesz 304.
- `description` i pola podobne to HTML oczyszczony przez serwis, a `title` i `summary` to zwykły tekst, który musisz sam zabezpieczyć przed wstawieniem na stronę.
- Ukryte szczegóły wyglądają tak jak ich brak. Incydent może też stracić szczegóły po czasie, więc nie traktuj swojej kopii jako trwałej.
- Nieznane pola pomijaj: API może dostać nowe.

## 3. Własny informator

### Zanim zaczniesz

1. Uzgodnij z administracją centrali slugi organizacji. Organizacja ma najwyżej jednego informatora i przed przypisaniem nie może mieć incydentów w centrali.
2. Odbierz token `inf_…`. Widać go tylko raz. To sekret: trzymaj go w zmiennej środowiskowej.
3. Do czasu aktywacji informatora centrala odpowiada na token kodem 401.

### Gotowy przykład

[`przyklady/informator.py`](przyklady/informator.py) to działający informator w jednym pliku (Python 3.10+). Sprawdza podpisy, wysyła zmienione incydenty, nadaje numery zgłoszeniom i pokazuje cudze incydenty. Można go użyć jako punktu wyjścia.

```bash
pip install cryptography
export INCYDENTARIUSZ_INFORMANT_TOKEN=inf_...
python3 docs/przyklady/informator.py docs/przyklady/incydenty.json
```

Najpierw wypróbuj go [na własnej centrali](#6-testy-na-własnej-centrali). Oficjalny rejestr jest publiczny, a wysłanego incydentu nie da się z niego usunąć przez API.

### Przebieg synchronizacji

Powtarzaj go co kilka minut (gotowa aplikacja robi to co minutę), także wtedy, gdy nie masz nic do wysłania:

1. `GET /hello` **bez tokenu**. Sprawdź podpis. Dopiero po tym wolno wysłać token.
2. `POST /sync` bez treści. Zastosuj decyzje z `rulings`.
3. `PUT /incidents/{id}` dla każdego zmienionego incydentu organizacji z listy `organizations`.
4. Jeśli odpowiedź z kroku 2 miała nagłówek `Incydentariusz-Pending-Requests` większy od 0: `GET /requests`, a potem `POST /requests/{id}` dla każdego zgłoszenia.

Po błędzie połączenia, kodzie 5xx albo złym podpisie przerwij przebieg i spróbuj później. Przerwy wydłużaj, np. od minuty do godziny.

## 4. Protokół

Wszystkie ścieżki zaczynają się od `/api/federation/v1`, np. `https://incydenty.koder95.pl/api/federation/v1/hello`. Treść to JSON w UTF-8, najwyżej 10 MiB. Daty są w UTC, np. `2026-12-20T09:30:00Z`.

### Nagłówki żądania

| Nagłówek | Wartość |
|---|---|
| `Incydentariusz-Nonce` | losowa, **nowa w każdym żądaniu**: 22–64 znaki `A-Z a-z 0-9 _ -`. Bez niej dostaniesz 400 bez podpisu |
| `Authorization` | `Bearer inf_…`, wszędzie poza `/hello` |
| `Content-Type` | `application/json`, gdy jest treść |

Nie podążaj za przekierowaniami: token trafiłby pod inny adres.

### Sprawdzanie podpisu

**Bez tego kroku oszust może podszyć się pod centralę i przejąć token.** Każda odpowiedź centrali na poprawne żądanie, także odmowa, ma dwa nagłówki:

- `Incydentariusz-Authorization`: upoważnienie w postaci `dane.podpis`,
- `Incydentariusz-Signature`: podpis tej odpowiedzi.

Podpisy to Ed25519. Klucze i podpisy są zapisane jako Base64 URL bez dopełnienia (`=`), a klucze publiczne w formacie X.509 (DER). Podpisywany ciąg to zawsze **`cel` + bajt `0x00` + `dane`**.

**1. Sprawdź upoważnienie.** Klucz główny wbuduj w program. Nie pobieraj go z sieci ani z ustawień:

```
MCowBQYDK2VwAyEAEknNHj8EWz-HUwXgzG23Sh-nCN5Mh9KWlmF_DmQ3oro
```

Zdekoduj `dane` i sprawdź podpis kluczem głównym dla celu `incydentariusz-central-authorization-v1`. Dopiero potem odczytaj trzy wiersze rozdzielone znakiem `\n`: data wydania, data ważności, publiczny klucz roboczy. Odrzuć upoważnienie, które:

- wygasło,
- ma datę wydania późniejszą niż za godzinę,
- jest starsze od ostatnio widzianego. Zapisuj więc najnowsze: tak działa unieważnianie skradzionego klucza.

**2. Sprawdź odpowiedź.** Kluczem roboczym, dla celu `incydentariusz-central-message-v1`. Dane to:

```
METODA\nŚCIEŻKA\nNONCE\nSTATUS\nTREŚĆ
```

- `ŚCIEŻKA` zaczyna się od `/api/federation/v1` i zawiera parametry zapytania, znak w znak jak w żądaniu.
- `NONCE` to wartość z Twojego żądania.
- `TREŚĆ` to surowe bajty odpowiedzi, przed odczytaniem JSON-u.

Odpowiedź bez podpisu, np. błąd serwera pośredniczącego, traktuj jak brak połączenia i nie czytaj jej treści. Podpis nie obejmuje nagłówków, w tym `Incydentariusz-Pending-Requests`; to tylko wskazówka.

### Punkty końcowe

| Żądanie | Odpowiedź 200 |
|---|---|
| `GET /hello` | `{"service": "incydentariusz", "version": 1}` |
| `POST /sync` | `informant`, `organizations`, `rulings`, `at` |
| `PUT /incidents/{id}` | `{"revision": 2, "changed": true}` |
| `GET /requests` | `{"requests": […]}`, najwyżej 20 naraz |
| `POST /requests/{id}` | `{"id": "…"}` |
| `GET /incidents` | incydenty innych instancji: `items`, `page`, `size`, `totalItems`; filtry jak w publicznym API |
| `GET /incidents/{id}` | szczegóły cudzego incydentu |

Odmowa ma postać `{"status": 422, "detail": "przyczyna"}`:

| Kod | Znaczenie | Co zrobić |
|---|---|---|
| 400 | zły JSON, identyfikator albo filtr | poprawić program |
| 401 | zły token albo nieaktywny informator | przerwać i sprawdzić token |
| 403 | organizacja nie jest Ci przypisana | poczekać na przypisanie |
| 404 | nie ma takiego zgłoszenia albo cudzego incydentu | pominąć |
| 409 | centrala ma nowszą rewizję | [naprawić numerację](#numery-i-rewizje) |
| 413 | treść jest za duża | skrócić |
| 422 | treść łamie regułę opisaną w `detail` | poprawić dane; samo ponowienie nie pomoże |

Cudze incydenty pobieraj w chwili wyświetlania i **nie zapisuj ich u siebie**. Taka jest zasada rejestru: treść, którą ktoś ukryje, ma zniknąć wszędzie.

## 5. Dane

### Numery i rewizje

- Identyfikator ma postać `INC-AAA-BBB-RRRR-NNNN`: slug organizacji, slug grupy, rok, numer od 1 z co najmniej czterema cyframi. Slugi mają 2–16 liter lub cyfr. **Numeru nie wolno użyć ponownie**, nawet po usunięciu szkicu.
- `revision` to liczba od 1, osobna dla każdego incydentu. Zwiększaj ją przy każdej zmianie wysyłanej treści. Ponowne wysłanie tej samej rewizji jest bezpieczne, ale nic nie zmienia (`changed: false`), nawet gdy treść jest inna.
- Zapisuj rewizje trwale. Po utracie zapisu dostaniesz 409, a `detail` poda numer znany centrali. Zacznij od następnego.
- Zawsze wysyłaj **cały** incydent. Pole, którego nie wyślesz, zniknie w centrali.

### Treść incydentu

Pełny przykład: [`przyklady/incydenty.json`](przyklady/incydenty.json) (do wysłania brakuje w nim tylko `revision`).

| Pole | Wymagane | Zasady |
|---|---|---|
| `revision` | tak | od 1 |
| `organization` | tak | slug małymi literami, taki jak w identyfikatorze |
| `group` | tak | `{slug, name}`; nieznaną grupę centrala założy. `inf` jest dla incydentów samej instancji |
| `project` | | `{slug, name}`; nieznany projekt centrala założy |
| `title` | tak | do 300 znaków |
| `summary` | | zwykły tekst do 1000 znaków, zawsze publiczny |
| `severity` | tak | `CRITICAL`, `HIGH`, `MEDIUM`, `LOW`, `INFORMATIONAL` |
| `status` | tak | `PUBLISHED`, `INVESTIGATING`, `MITIGATED`, `RESOLVED`, `REJECTED` |
| `detectedAt` | tak | chwila wykrycia |
| `occurredAt` | | chwila wystąpienia |
| `detectedDateOnly`, `occurredDateOnly` | | `true`, gdy znany jest tylko dzień; podaj wtedy południe tego dnia |
| `publishedAt` | tak | chwila publikacji |
| `resolvedAt`, `updatedAt` | | |
| `categories` | | slugi ze [słownika centrali](https://incydenty.koder95.pl/taxonomy); nieznane są pomijane bez błędu |
| `detailsHidden` | | `true` tylko wtedy, gdy świadomie wysyłasz ukryte szczegóły (niżej) |
| `description` | | Markdown do 100 000 znaków |
| `impact`, `rootCause`, `recommendations` | | Markdown do 10 000 znaków |
| `leakedData` | | rodzaje danych: `IDENTITY`, `NATIONAL_ID`, `CONTACT`, `CREDENTIALS`… Pełna lista jest w [`LeakedData`](../incydentariusz-core/src/main/java/pl/koder95/incydentariusz/incident/LeakedData.java). Nigdy same dane |
| `leakedDataNote` | | do 300 znaków |
| `timeline` | | `{type, occurredAt, dateOnly, text}`; `type`: `DETECTION`, `ANALYSIS`, `CONTAINMENT`, `ERADICATION`, `RECOVERY`, `NOTE`; daty nie z przyszłości |
| `iocs` | | `{type, value, note}`; `type`: `IP`, `DOMAIN`, `URL`, `FILE_HASH`, `IDENTITY`, `FILE`, `OTHER` (wtedy `note` jest wymagane); bez powtórzeń |
| `references` | | `{label, url}`; tylko `https://` |
| `affected` | | [powiązania z organizacjami](#powiązania-z-innymi-organizacjami) |
| `report` | | `{publishedAt, summary, vulnerabilities}`; pierwsze dwa wymagane |
| `attachments` | | `true`, gdy incydent ma załącznik, a Twoja instancja ma panel gotowej aplikacji. Inaczej pomiń |

Pozycja `vulnerabilities` to `{kind, id, title, cvss, status, fixedVersion, note}`, gdzie `kind` to `CVE` albo `CWE`, a `status` to `SUSPECTED`, `CONFIRMED`, `REMEDIATED`, `NOT_AFFECTED` albo `RISK_ACCEPTED`.

### Co wolno wysłać

- **Tylko opublikowane incydenty.** Szkic zostaje u Ciebie. Centrala odrzuci status `DRAFT`, ale jego treść i tak już by do niej dotarła.
- **Bez autorów, zadań, plików i wewnętrznych ustaleń.** Protokół nie ma na nie pól; nie wpisuj ich w opis.
- **Ukryte szczegóły:** wyślij incydent bez pól od `description` do `report`. Dla centrali wygląda jak incydent z samym podsumowaniem. Gdy ukryjesz je później, wyślij nową rewizję bez tych pól, a centrala usunie je także z historii. Wysyłanie ich z `detailsHidden: true` jest możliwe, ale odradzane: zobaczą je administratorzy centrali i członkowie organizacji.
- **Incydentu nie da się usunąć.** Pomyłkę oznacz statusem `REJECTED`.

### Zgłoszenia złożone w centrali

Członek organizacji może zgłosić incydent w centrali. Numer nadajesz Ty:

```json
{"id": "bcd4974b-…", "organization": "firma", "group": "web", "detailsHidden": false,
 "details": {"title": "Zgłoszony w centrali", "severity": "LOW", "detectedAt": "2026-12-23T11:00:00Z", "detectedDateOnly": true}}
```

Uwaga: `details` ma częściowo inne nazwy pól niż wysyłany incydent: `descriptionMd`, `projectSlug`, `categorySlugs`, a `affected` to lista samych odnośników. `group` może być `null`, gdy centrala nie zna żadnej grupy organizacji.

1. Utwórz u siebie **szkic** i zapisz go razem z `id` zgłoszenia. Dopiero potem odpowiedz.
2. Przyjęcie: `{"publicId": "INC-FIRMA-WEB-2026-0002", "note": null}`. W `note` możesz napisać, co pominięto.
3. Odmowa: `{"publicId": null, "note": "Przyczyna", "groups": [{"slug": "web", "name": "Serwisy WWW"}]}`. Przyczyna jest wymagana, a grupy pomogą poprawić zgłoszenie.

Bez odpowiedzi centrala poda to samo zgłoszenie ponownie. Rozpoznaj je po `id` i odpowiedz tym samym numerem, inaczej powstaną dwa incydenty.

### Powiązania z innymi organizacjami

`affected` to `{reference, projectName, hidden, hideRequestedAt, hideReason}`, gdzie `reference` to `organizacja` albo `organizacja/projekt`. Zacznij od samego `reference`. Organizacje nieznane centrali są pomijane.

Decyzje zapadają w centrali. `/sync` zwraca je w `rulings`: `incident`, `reference`, `state`, `hidden`, `hideRequest`, `hideRequestedAt`.

| `state` | Co zrobić |
|---|---|
| `PENDING` | czeka na zgodę wskazanej organizacji; nie pokazuj go publicznie |
| `CONFIRMED` | pokazuj, chyba że `hidden` to `true` |
| `REJECTED` | nie pokazuj publicznie |
| `SEVERED` | usuń u siebie i nie wysyłaj ponownie. Ponowne wysłanie po usunięciu tworzy nowe wskazanie |

Przysyłaj z powrotem ostatnio znaną wartość `hidden`. Wniosek o ukrycie składasz, podając `hideRequestedAt` i `hideReason`.

## 6. Testy na własnej centrali

Oficjalna centrala nie służy do prób, a własna wymaga klucza roboczego podpisanego kluczem głównym. Na potrzeby testów utwórz więc własny klucz główny i wbuduj go w **lokalną kopię** aplikacji. Tej zmiany nie wysyłaj do repozytorium: klucz wbudowany w projekt zmienia tylko właściciel.

Potrzebujesz JDK 21 i Dockera.

```bash
git clone https://github.com/koder95/incydentariusz.git && cd incydentariusz
docker compose up -d postgres mailpit
./mvnw package -DskipTests

mkdir ../klucze
java -jar incydentariusz-starter/target/incydentariusz.jar central-keys root ../klucze
```

Wpisz zawartość `../klucze/root-public.txt` do stałej `EMBEDDED` w pliku [`CentralRootKey.java`](../incydentariusz-core/src/main/java/pl/koder95/incydentariusz/federation/CentralRootKey.java). Potem zbuduj aplikację ponownie, wydaj klucz roboczy i uruchom centralę:

```bash
./mvnw package -DskipTests
java -jar incydentariusz-starter/target/incydentariusz.jar central-keys issue ../klucze/root-private.key ../klucze 30

set -a; . ../klucze/central-*.env; set +a
INCYDENTARIUSZ_MODE=CENTRAL SPRING_PROFILES_ACTIVE=dev java -jar incydentariusz-starter/target/incydentariusz.jar
```

1. Otwórz <http://localhost:8080> i zaloguj się jako `informator@incydentariusz.local` z hasłem `informator-dev`.
2. Załóż organizację `firma`. W zakładce „Informatorzy” utwórz grupę INF i zarejestruj informatora. Adres instancji może być dowolny z `https://`.
3. Skopiuj token, aktywuj informatora i przypisz mu organizację `firma`.
4. W swojej kopii `informator.py` wpisz ten sam klucz do `ROOT_KEY` i uruchom:

```bash
export INCYDENTARIUSZ_CENTRAL_URL=http://localhost:8080
export INCYDENTARIUSZ_INFORMANT_TOKEN=inf_...
python3 docs/przyklady/informator.py docs/przyklady/incydenty.json
```

Oczekiwany wynik: `INC-FIRMA-WEB-2026-0001: wysłano rewizję 1`. Drugie uruchomienie nic nie wyśle.

### Co sprawdzić przed połączeniem z oficjalną centralą

- [ ] Z niewłaściwym kluczem głównym program przerywa pracę, **zanim** wyśle token.
- [ ] Odpowiedź ze zmienioną treścią albo powtórzona ze starszego żądania jest odrzucana.
- [ ] Przebieg bez zmian niczego nie wysyła.
- [ ] Przerwanie między utworzeniem szkicu a odpowiedzią nie tworzy drugiego numeru.
- [ ] Szkic i ukryte szczegóły nie pojawiają się w wysyłanej treści ani w dzienniku.
- [ ] Token nie trafia do dziennika ani repozytorium.

## 7. Praca nad samą aplikacją

Zamiast pisać informatora od zera, możesz rozwinąć gotowego. Projekt ma licencję [Apache 2.0](../LICENSE): możesz go zmieniać i rozpowszechniać, zachowując informacje o licencji i autorstwie oraz oznaczając zmienione pliki.

- Moduły, budowanie i konfiguracja: [README](../README.md). Zasady zmian: [AGENTS.md](../AGENTS.md).
- Logika bez interfejsu to moduł `incydentariusz-core`.
- Strona informatora jest w pakiecie `federation`: `CentralClient` (podpisy), `CentralSync` (przebieg), `IncidentMessages` (co wychodzi na zewnątrz).
- Zmiana protokołu musi działać ze starszymi informatorami: dodawaj pola opcjonalne, a zmianę łamiącą zgodność wprowadź pod nową ścieżką, `/api/federation/v2`.
