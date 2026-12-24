# Plan wydania 1.0

Kamienie milowe 1–8 są zrobione. Ten plan opisuje, co zostało do wydania 1.0. **Co** serwis ma robić, określają [WYMAGANIA](WYMAGANIA.md). Plan wcześniejszych prac jest w historii gita, a plik można usunąć po wydaniu.

Stan na 24.12.2026.

## 1. Gotowe

- Wszystkie wymagania mają stan ✅, a scenariusz 7 (centrala i informator) ma własny test całości.
- Odzyskiwanie hasła i weryfikacja kodem z aplikacji (R-AUTH-11, R-AUTH-12).
- Instrukcje [dla centrali](INSTRUKCJA-CENTRALI.md) i [dla informatora](INSTRUKCJA-INFORMATORA.md). Przykład informatora sprawdzony w profilu `prod`: HTTPS, poczta przez STARTTLS, kopia i odtworzenie.

## 2. Do zrobienia

Kolejność ma znaczenie: przegląd bezpieczeństwa może zmienić kod, więc próba całości jest po nim.

### 2.1 Scalenie do `main` (S)

Prace po PR #8 są na gałęzi roboczej: kroki 8.3–8.6, kategorie i wycieki danych, oś czasu według dat, instrukcje, hasła i kody.

- **Gotowe, gdy** PR ma zielone CI, razem z budową obrazu Dockera, i jest scalony przez właściciela.

### 2.2 Przegląd bezpieczeństwa (L)

- Ukryte szczegóły (R-INC-8), szkice i zależności (R-DEP-3) w każdym kanale: strony, API, Atom, e-mail, wyszukiwarka, centrala.
- Federacja: podpisy, tokeny, dane od wrogiego informatora i od fałszywej centrali.
- Logowanie: reset hasła, kody, klucz dostępu, limity prób, kończenie sesji.
- Załączniki: rozpoznawanie typu, nazwy, pobieranie.
- Czas odpowiedzi przy rejestracji: nowy adres trwa dłużej niż zajęty, więc może zdradzać, że konto istnieje (R-AUTH-2).
- Znane podatności w zależnościach Maven, npm i w obrazie bazowym.
- **Gotowe, gdy** każde znalezisko jest poprawione z testem albo opisane jako przyjęte ryzyko.

### 2.3 Migracja z danymi (M)

Dotąd migracje były sprawdzane głównie na pustej bazie i danych demonstracyjnych.

- Baza w stanie po KM 6, z incydentami, raportami i subskrypcjami, zaktualizowana do bieżącej wersji.
- **Gotowe, gdy** test automatyczny przechodzi, a treść incydentów, numery i uprawnienia są bez zmian.

### 2.4 Próba całości na obrazie produkcyjnym (M)

- Dziewięć scenariuszy z sekcji 16 wymagań, ręcznie, na obrazie zbudowanym z `Dockerfile`, w profilu `prod`, według instrukcji.
- Centrala z **prawdziwym kluczem roboczym** i logowaniem właściciela kluczem dostępu. Ten krok wykonuje właściciel, bo tylko on ma klucz główny.
- Kod QR zeskanowany prawdziwą aplikacją uwierzytelniającą.
- **Gotowe, gdy** scenariusze przechodzą bez kroków spoza instrukcji.

### 2.5 Przegląd interfejsu (S)

- Każdy widok na 375, 768 i 1280 px, w jasnym i ciemnym motywie; obsługa z klawiatury i etykiety dla czytników ekranu.
- **Gotowe, gdy** nic się nie ucina ani nie przewija w poziomie, a wszystkie działania są dostępne z klawiatury.

### 2.6 Wydanie (S)

1. Wersja `1.0.0` w plikach `pom.xml` i lista zmian w `CHANGELOG.md`.
2. Podpisany tag `v1.0.0` i wydanie na GitHubie.
3. Wdrożenie centrali pod `https://incydenty.koder95.pl` i podłączenie pierwszego informatora.
4. Kopia zapasowa centrali odtworzona na próbę na innym serwerze.

## 3. Decyzje właściciela

| # | Pytanie | Rekomendacja |
|---|---|---|
| W1 | Na jakiej licencji jest projekt? W repozytorium nie ma pliku `LICENSE`, więc inni nie mogą legalnie uruchomić swojego informatora. | Wybrać licencję przed 1.0 |
| W2 | Czy publikować gotowy obraz Dockera? Dziś każdy buduje go sam. | Tak, w rejestrze GitHuba, z tagiem wersji |
| W3 | Czy właściciel ma móc dodać zapasowy klucz dostępu w interfejsie? Dziś utrata klucza wymaga polecenia w bazie. | Tak, przed 1.0 |
| W4 | Czy szyfrować sekrety weryfikacji kodem w bazie? Wymaga to nowego sekretu w środowisku, a jego utrata wyłączyłaby kody wszystkim. | Po 1.0; do tego czasu chronić kopie bazy |
| W5 | Czy osoby spoza zespołu mają widzieć autorów wpisów osi czasu? API i centrala ich nie podają, a strona incydentu tak. | Ukryć |

## 4. Po wydaniu

- Data wystąpienia na stronie incydentu; dziś jest tylko w formularzu i historii.
- Powiadomienie zarządcy o nowym wskazaniu jego organizacji.
- Powiadomienie o przyjęciu albo odrzuceniu zgłoszenia przekazanego informatorowi.

## 5. Zasady dla każdego PR

- Zmiana schematu to nowy changeset, od `026` wzwyż.
- Test przypadku dozwolonego i zabronionego dla każdej reguły dostępu.
- Aktualizacja `WYMAGANIA.md`, a dla nowych zmiennych także README i `compose.yaml`.
- `./mvnw -B verify` z działającym Dockerem, bez testów „Skipped”.
