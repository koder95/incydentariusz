# Plan wydania 1.0

Kamienie milowe 1–8 są zrobione. Ten plan opisuje, co zostało do wydania 1.0. **Co** serwis ma robić, określają [WYMAGANIA](WYMAGANIA.md). Plan wcześniejszych prac jest w historii gita, a plik można usunąć po wydaniu.

Stan na 24.12.2026.

## 1. Gotowe

- Wszystkie wymagania mają stan ✅, a scenariusz 7 (centrala i informator) ma własny test całości.
- Odzyskiwanie hasła i weryfikacja kodem z aplikacji (R-AUTH-11, R-AUTH-12).
- Instrukcja [dla programistów](INSTRUKCJA-PROGRAMISTY.md) z przykładowym informatorem, sprawdzonym na własnej centrali.
- Instrukcje [dla centrali](INSTRUKCJA-CENTRALI.md) i [dla informatora](INSTRUKCJA-INFORMATORA.md). Obraz z `Dockerfile` buduje się i startuje w profilu `prod`. Przykład informatora sprawdzony w tym profilu: HTTPS, poczta przez STARTTLS, kopia i odtworzenie.

## 2. Do zrobienia

Kolejność ma znaczenie: przegląd bezpieczeństwa może zmienić kod, więc próba całości jest po nim.

### 2.1 Scalenie do `main` (S)

Prace po PR #8 są na gałęzi roboczej: kroki 8.3–8.6, kategorie i wycieki danych, oś czasu według dat, instrukcje, hasła i kody.

- **Gotowe, gdy** PR ma zielone CI, razem z budową obrazu Dockera, i jest scalony przez właściciela.

### 2.2 Wymogi prawne (L)

Przepisy i to, kogo dotyczą, opisuje [PRAWO.md](PRAWO.md). Każda instancja ma to wbudowane, a operator podaje tylko swoje dane.

| Etap | Zakres | Stan |
|---|---|---|
| 1 | Dane operatora w konfiguracji, strony: prywatność, regulamin, kontakt, dostępność | ✅ |
| 2 | Informacja o danych i akceptacja regulaminu przy rejestracji (od 16 lat), „Zgłosił” ukryte przed gośćmi | ✅ |
| 3 | „Twoje dane”: pobranie, poprawienie, usunięcie konta (wpisy zostają bez autora) | ✅ |
| 4 | Okresy przechowywania i codzienne usuwanie | ✅ |
| 5 | Zgłaszanie treści, decyzje z uzasadnieniem, blokada incydentu, czyszczenie danych z historii | ✅ |
| 6 | Przegląd WCAG 2.1 AA, lista kontrolna i wzory dla operatora, `SECURITY.md` | ✅ |
| 7 | Po stronie właściciela: dane do stopki, umowy powierzenia z hostingiem i pocztą, sprawdzenie tekstów przez prawnika | ⬜ |

- **Gotowe, gdy** wszystkie etapy są zrobione, a prawnik zatwierdził teksty.

### 2.3 Przegląd bezpieczeństwa (L)

- Ukryte szczegóły (R-INC-8), szkice i zależności (R-DEP-3) w każdym kanale: strony, API, Atom, e-mail, wyszukiwarka, centrala.
- Federacja: podpisy, tokeny, dane od wrogiego informatora i od fałszywej centrali.
- Logowanie: reset hasła, kody, klucz dostępu, limity prób, kończenie sesji.
- Załączniki: rozpoznawanie typu, nazwy, pobieranie.
- Czas odpowiedzi przy rejestracji: nowy adres trwa dłużej niż zajęty, więc może zdradzać, że konto istnieje (R-AUTH-2).
- Znane podatności w zależnościach Maven, npm i w obrazie bazowym.
- **Gotowe, gdy** każde znalezisko jest poprawione z testem albo opisane jako przyjęte ryzyko.

### 2.4 Migracja z danymi (M)

Dotąd migracje były sprawdzane głównie na pustej bazie i danych demonstracyjnych.

- Baza w stanie po KM 6, z incydentami, raportami i subskrypcjami, zaktualizowana do bieżącej wersji.
- **Gotowe, gdy** test automatyczny przechodzi, a treść incydentów, numery i uprawnienia są bez zmian.

### 2.5 Próba całości na obrazie produkcyjnym (M)

- Wszystkie scenariusze z sekcji 17 wymagań, ręcznie, na obrazie zbudowanym z `Dockerfile`, w profilu `prod`, według instrukcji.
- Centrala z **prawdziwym kluczem roboczym** i logowaniem właściciela kluczem dostępu. Ten krok wykonuje właściciel, bo tylko on ma klucz główny.
- Kod QR zeskanowany prawdziwą aplikacją uwierzytelniającą.
- **Gotowe, gdy** scenariusze przechodzą bez kroków spoza instrukcji.

### 2.6 Przegląd interfejsu (S)

- Każdy widok na 375, 768 i 1280 px, w jasnym i ciemnym motywie; obsługa z klawiatury i etykiety dla czytników ekranu.
- Zrobione w kroku 2.2: axe-core bez błędów poziomu A i AA na wszystkich głównych widokach i w oknach dialogowych, oba motywy, szerokości 320, 375 i 1280 px, przejście klawiaturą.
- Zostało: próba z czytnikiem ekranu (np. NVDA) i widoki dodane później.
- **Gotowe, gdy** nic się nie ucina ani nie przewija w poziomie, a wszystkie działania są dostępne z klawiatury.

### 2.7 Wydanie (S)

1. Wersja `1.0.0` w plikach `pom.xml` i lista zmian w `CHANGELOG.md`.
2. Podpisany tag `v1.0.0`, który publikuje obraz i tworzy wydanie na GitHubie. Wcześniej próba na `v1.0.0-RC1`. Po pierwszej publikacji sprawdź, czy pakiet jest publiczny, i w razie potrzeby zmień to w jego ustawieniach.
3. Wdrożenie centrali pod `https://incydenty.koder95.pl` i podłączenie pierwszego informatora.
4. Kopia zapasowa centrali odtworzona na próbę na innym serwerze.

## 3. Decyzje właściciela

Podjęte 24.12.2026:

| # | Decyzja |
|---|---|
| W1 | Licencja Apache 2.0 |
| W2 | Tag wersji publikuje obraz `ghcr.io/koder95/incydentariusz` |
| W3 | Zapasowe klucze dostępu właściciela dodaje się i usuwa w ustawieniach konta |
| W4 | Sekrety weryfikacji kodem są w bazie zaszyfrowane |
| W5 | Autorów wpisów osi czasu widzi tylko zespół |
| W6 | „Zgłosił” widzi tylko zespół (w kroku 2.2) |
| W7 | Centralę prowadzi osoba prywatna |
| W8 | Po usunięciu konta wpisy zostają bez autora |
| W9 | Konto można założyć od 16 lat |

## 4. Po wydaniu

- Data wystąpienia na stronie incydentu; dziś jest tylko w formularzu i historii.
- Powiadomienie zarządcy o nowym wskazaniu jego organizacji.
- Powiadomienie o przyjęciu albo odrzuceniu zgłoszenia przekazanego informatorowi.

## 5. Zasady dla każdego PR

- Zmiana schematu to nowy changeset, od `029` wzwyż.
- Test przypadku dozwolonego i zabronionego dla każdej reguły dostępu.
- Aktualizacja `WYMAGANIA.md`, a dla nowych zmiennych także README i `compose.yaml`.
- `./mvnw -B verify` z działającym Dockerem, bez testów „Skipped”.
