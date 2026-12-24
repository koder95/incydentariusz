# Wymogi prawne

Dla osób i firm, które prowadzą własną instancję Incydentariusza (centralę albo informatora). Stan prawny na 24.12.2026.

> To nie jest porada prawna. Tabela powstała z opracowań i wyników wyszukiwania, a nie z lektury ogłoszonych aktów. Przed uruchomieniem publicznego serwisu daj regulamin i politykę prywatności do sprawdzenia prawnikowi.

## Co obowiązuje

| Przepisy | Czy dotyczą | Co z tego wynika |
|---|---|---|
| **RODO** i ustawa o ochronie danych osobowych | **Tak**, także gdy serwis prowadzi osoba prywatna: jest publiczny i ma konta | Polityka prywatności, prawa osób, okresy przechowywania, rejestr czynności, zgłaszanie naruszeń |
| **Prawo komunikacji elektronicznej**, art. 399–400 (cookies) | Tak, ale serwis zapisuje tylko cookie sesji i wybrany motyw | Opis w polityce prywatności, bez banera zgody. Dodanie analityki wymagałoby zgody |
| **Ustawa o świadczeniu usług drogą elektroniczną** | Wprost przy działalności zarobkowej lub zawodowej | Dane usługodawcy, regulamin, reklamacje. Serwis ma je zawsze |
| **Akt o usługach cyfrowych** (DSA, rozp. 2022/2065) | Prawdopodobnie u firm; niepewne w bezpłatnym serwisie osoby prywatnej. Zwolnienie małych firm (art. 19) dotyczy tylko sekcji o platformach | Punkt kontaktowy, zgłaszanie treści, uzasadnienie decyzji |
| Polska ustawa do DSA (Dz.U. 2026 poz. 1296) | W mocy od 6.11.2026; koordynatorem jest Prezes UKE. Druga ustawa, o nakazach blokowania, została zawetowana 13.11.2026 | Informacja o skardze do UKE |
| **Dostępność**: ustawa z 26.04.2024 | Zwykle nie: serwis nie jest sklepem ani inną wymienioną w niej usługą | WCAG 2.1 AA stosujemy dobrowolnie |
| Dostępność podmiotów publicznych (ustawa z 4.04.2019) | Tylko gdy instancję prowadzi podmiot publiczny | Własna deklaracja dostępności |
| **KSC / NIS2** (nowelizacja w mocy od 3.04.2026) | Nie sam serwis, ale może organizacje, które zgłaszają w nim incydenty | Publikacja tutaj **nie zastępuje** zgłoszenia do CSIRT ani zgłoszenia naruszenia do UODO w 72 h |
| Cyber Resilience Act | Niezarobkowe otwarte oprogramowanie jest poza zakresem | Bez obowiązków |

## Zanim uruchomisz serwis

1. **Dane operatora.** Ustaw `INCYDENTARIUSZ_LEGAL_OPERATOR` i `INCYDENTARIUSZ_LEGAL_EMAIL`. Bez nich nikt nie założy konta. Firma podaje też adres, NIP i numer w rejestrze. Wszystkie zmienne opisuje [README](../README.md#konfiguracja).
2. **Dostawcy.** Wpisz dostawcę serwera i poczty (`…_HOSTING`, `…_MAIL_PROVIDER`). Z każdym zawrzyj **umowę powierzenia danych**; zwykle jest w panelu klienta albo w załączniku do regulaminu usługi.
3. **Miejsce danych.** Sprawdź, czy dane zostają w Europejskim Obszarze Gospodarczym. Jeśli nie, opisz to w `…_TRANSFERS`, bo inaczej polityka prywatności powie nieprawdę.
4. **Kopie zapasowe.** Ustaw, po ilu dniach je kasujesz (`…_BACKUP_DAYS`), i rzeczywiście je kasuj.
5. **Teksty.** Przeczytaj `/privacy`, `/terms`, `/contact` i `/accessibility` na swojej instancji. Daj je do sprawdzenia prawnikowi. Zmiany wprowadzisz własnymi plikami w `…_DIR`; po istotnej zmianie regulaminu podnieś `…_TERMS_VERSION`, a serwis poprosi o ponowną akceptację.
6. **Rejestr czynności.** Uzupełnij wzór poniżej i trzymaj go u siebie.
7. **Skrzynka kontaktowa.** Ktoś musi ją czytać: płyną z niej terminy ustawowe.
8. **Inspektor ochrony danych** jest obowiązkowy między innymi w podmiotach publicznych. Kontakt podaj w `…_DPO`.
9. **Podmiot publiczny** zastępuje `accessibility.md` własną deklaracją dostępności według ustawowego wzoru.

## Rejestr czynności przetwarzania: wzór

| Czynność | Kogo dotyczy | Jakie dane | Podstawa (RODO) | Odbiorcy | Jak długo |
|---|---|---|---|---|---|
| Konta | osoby z kontem | e-mail, nazwa, skrót hasła, metody weryfikacji, zespoły, subskrypcje, powiadomienia, wersja regulaminu | art. 6 ust. 1 lit. b | hosting, poczta | do usunięcia konta; bez potwierdzonego adresu 7 dni; powiadomienia 12 miesięcy |
| Ochrona serwisu | wszyscy odwiedzający | adres IP w pamięci, wpisy w dzienniku serwera | art. 6 ust. 1 lit. f | hosting | w pamięci najwyżej godzina; dzienniki według Twoich ustawień |
| Wiadomości e-mail | osoby z kontem i zgłaszające treść | adres, treść wiadomości | art. 6 ust. 1 lit. b i f | hosting, poczta | w kolejce 30 dni |
| Zgłoszenia treści | osoby zgłaszające | podpis, e-mail, treść zgłoszenia | art. 6 ust. 1 lit. c i f | hosting, poczta | 3 lata od decyzji |
| Treść incydentów | osoby wymienione mimo zakazu | to, co wpisał zespół | art. 6 ust. 1 lit. f | wszyscy, jeśli treść jest publiczna; centrala | do usunięcia treści |
| Kopie zapasowe | jak wyżej | cała baza i załączniki | art. 6 ust. 1 lit. f | hosting | według `…_BACKUP_DAYS` |

Dopisz administratora, jego kontakt i środki bezpieczeństwa: HTTPS, hasła jako skróty, zaszyfrowane sekrety kodów, dostęp według ról, limity prób, kopie zapasowe.

## Codzienna obsługa

### Wniosek o dane

Na wniosek z RODO odpowiadasz **najpóźniej w miesiąc**. Najpierw upewnij się, kto pisze, na przykład odpowiadając na adres przypisany do konta.

| O co prosi | Co robisz |
|---|---|
| Kopia danych, przeniesienie, poprawienie | Osoba robi to sama: menu konta → „Twoje dane” |
| Usunięcie konta | Tak samo, a gdy nie może się zalogować: „Moderacja” → „Usuń konto…” |
| Usunięcie danych z incydentu | Strona incydentu → „Moderacja” → „Usuń treść pól…”. Czyści też historię zmian. Wpisy osi czasu, wskaźniki, źródła i załączniki usuń osobno |
| Sprzeciw albo ograniczenie | Oceń i odpowiedz pisemnie; w razie potrzeby zablokuj incydent na czas sprawdzania |

Wyczyszczona treść może przez krótki czas zostać w wysłanych już e-mailach i w kopiach zapasowych. **Po odtworzeniu kopii powtórz usunięcia wykonane po jej zrobieniu.** Prowadź w tym celu osobną listę: data i numer konta albo incydentu, bez usuniętych danych.

### Zgłoszenie treści

Zgłoszenia są w „Moderacja” → „Zgłoszenia treści”. Osoba zgłaszająca dostaje od razu potwierdzenie.

1. Rozpatrz je bez zbędnej zwłoki. Uwzględnij prawa obu stron, także wolność wypowiedzi i interes publiczny.
2. Wybierz blokadę, inne działania albo odrzucenie. W uzasadnieniu wskaż przepis lub punkt regulaminu i fakty. Nie pisz, kto zgłosił.
3. Decyzję z pouczeniem dostają osoba zgłaszająca, a przy działaniach także zarządcy organizacji i autor. Odwołania przyjmuj 6 miesięcy i niech w miarę możliwości rozpatrzy je inna osoba.
4. Gdy treść wskazuje na przestępstwo zagrażające życiu lub bezpieczeństwu ludzi, zawiadom Policję albo prokuraturę.

**Blokada** ukrywa incydent przed wszystkimi poza zespołem. Zadziała od razu, więc użyj jej, gdy trzeba szybko zatrzymać rozpowszechnianie, a szczegóły sprawdzić potem.

### Naruszenie ochrony danych

Wyciek, utrata albo nieuprawniony dostęp do danych z tego serwisu:

1. Zatrzymaj naruszenie i zabezpiecz ślady.
2. **W 72 godziny** od stwierdzenia zgłoś je Prezesowi UODO, chyba że ryzyko dla osób jest mało prawdopodobne.
3. Przy wysokim ryzyku zawiadom też osoby, których dane dotyczą.
4. Zapisz każde naruszenie u siebie, także niezgłoszone.

Wpis w Incydentariuszu nie zastępuje żadnego z tych kroków.

## Centrala i informatorzy

- Każda instancja ma **osobnego administratora danych**. Centrala nie przetwarza danych w imieniu informatora, więc zwykle nie potrzeba między nimi umowy powierzenia.
- Informator wysyła opublikowane incydenty bez nazw i adresów osób z zespołu. Ukrytych szczegółów domyślnie nie wysyła.
- Informator poprawia i usuwa treść u siebie, a zmiana trafia do centrali. Dawna treść zostaje jednak w historii w centrali, więc przy danych osobowych napisz też do jej administracji.
- Blokada w centrali dotyczy tylko jej kopii i trwa mimo kolejnych zmian od informatora. Jeśli centrala usunie treść pola, następna rewizja może ją przywrócić, dlatego do czasu poprawki u informatora lepsza jest blokada.
- Blokada u informatora wstrzymuje wysyłanie incydentu, ale nie wycofuje go z centrali.

## Dzienniki serwera

Aplikacja nie zapisuje adresów IP odwiedzających. Może to robić serwer pośredniczący (Caddy, nginx) albo dostawca hostingu. Caddy z przykładu w instrukcji nie prowadzi dziennika żądań. Jeśli go włączysz, ustaw kasowanie, na przykład po 14 dniach, i dopisz to do polityki prywatności.

## Kiedy wrócić do tego dokumentu

- Serwis zaczyna zarabiać, przyjmować reklamy albo przejmuje go firma.
- Dochodzi analityka, zewnętrzne skrypty, newsletter lub nowy dostawca.
- Zmieniają się przepisy. Zwłaszcza sprawdź, czy uchwalono nową wersję zawetowanej ustawy o blokowaniu treści.

## Pytania do prawnika

1. Czy DSA i ustawa o świadczeniu usług drogą elektroniczną obejmują centralę, którą bezpłatnie prowadzi osoba prywatna?
2. Czy osoby w wieku 16–17 lat mogą samodzielnie zawrzeć umowę o konto?
3. Czy punkt 5 regulaminu wystarcza jako licencja na wpisy, także po usunięciu konta?
4. Czy okresy przechowywania, zwłaszcza 3 lata dla zgłoszeń, są właściwe?
