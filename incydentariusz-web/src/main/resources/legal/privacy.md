{{^complete}}
**Prowadzący ten serwis nie podał jeszcze swoich danych, więc ten dokument jest niepełny.**

{{/complete}}
## Kto odpowiada za Twoje dane

Administratorem danych jest **{{operator}}**{{#address}}, {{address}}{{/address}}. W sprawie danych osobowych napisz na adres {{email}}.
{{#dpo}}

Inspektor ochrony danych: {{dpo}}.
{{/dpo}}

Każda instancja Incydentariusza ma własnego administratora danych. Ten dokument dotyczy tylko serwisu {{baseUrl}}.

## Przeglądanie bez konta

Serwis można czytać bez konta. Przetwarzamy wtedy tylko to, co jest potrzebne do wyświetlenia strony i ochrony serwisu:

- adres IP, trzymany w pamięci najwyżej godzinę, żeby ograniczać liczbę prób logowania, rejestracji i zgłoszeń;
- dane techniczne żądań w dziennikach serwera, jeśli prowadzi je dostawca hostingu.

Podstawa: nasz uzasadniony interes, czyli bezpieczeństwo serwisu (art. 6 ust. 1 lit. f RODO).

## Konto

- **Adres e-mail:** do logowania, potwierdzenia konta i wiadomości o jego bezpieczeństwie.
- **Nazwa wyświetlana:** podpisuje Twoje wpisy. Widzą ją zespół organizacji, do której należysz, i administracja serwisu. Może być pseudonimem.
- **Hasło:** przechowujemy tylko jego skrót, z którego nie da się go odczytać.
- **Dane dodatkowej weryfikacji**, jeśli ją włączysz: zaszyfrowany sekret aplikacji, skróty kodów zapasowych albo klucze dostępu.
- **Przynależność do zespołów, zadania, subskrypcje i powiadomienia.**
- **Wersja zaakceptowanego regulaminu i data akceptacji.**

Podstawa: umowa o korzystanie z serwisu (art. 6 ust. 1 lit. b RODO), a dla danych o akceptacji regulaminu i bezpieczeństwie konta nasz uzasadniony interes (lit. f). Adres e-mail widzą administracja serwisu i zarządcy organizacji, do której należysz. Podanie danych jest dobrowolne, ale bez adresu, nazwy i hasła nie da się założyć konta.

## Dane w treści incydentów

Incydenty publikują organizacje. Opis incydentu nie powinien zawierać danych osób, których dotyczy. Jeśli mimo to znajdziesz w serwisie swoje dane, [zgłoś to]({{baseUrl}}/report) albo napisz na {{email}}.

Zgłoszenie treści zawiera to, co wpiszesz, w tym Twoje imię i nazwisko albo nazwę oraz adres e-mail. Potrzebujemy ich, żeby rozpatrzyć zgłoszenie i na nie odpowiedzieć (art. 6 ust. 1 lit. c i f RODO). Osobom, których wpis zgłaszasz, nie mówimy, od kogo pochodzi zgłoszenie.

## Komu przekazujemy dane

{{#hosting}}
- Dostawcy serwera: {{hosting}}.
{{/hosting}}
{{^hosting}}
- Dostawcy serwera, na którym działa serwis.
{{/hosting}}
{{#mailProvider}}
- Dostawcy poczty, która wysyła wiadomości: {{mailProvider}}.
{{/mailProvider}}
{{^mailProvider}}
- Dostawcy poczty, która wysyła wiadomości.
{{/mailProvider}}
{{#sends}}
- Centrali rejestru ({{centralUrl}}): opublikowane incydenty organizacji, które ją do tego upoważniły. Nie wysyłamy nazw ani adresów osób z zespołu. Centrala dostaje też treść wyszukiwania w „Innych instancjach”, bez informacji, kto szuka.
{{/sends}}
- Organom, które mają prawo zażądać danych.

Nie sprzedajemy danych, nie profilujemy i nie podejmujemy automatycznych decyzji.

{{#transfers}}
Przekazywanie poza Europejski Obszar Gospodarczy: {{transfers}}
{{/transfers}}
{{^transfers}}
Nie przekazujemy danych poza Europejski Obszar Gospodarczy.
{{/transfers}}

## Jak długo

- Konto: do jego usunięcia. Konto bez potwierdzonego adresu znika po {{unconfirmedDays}} dniach.
- Powiadomienia w serwisie: {{notificationMonths}} miesięcy.
- Kolejka wysłanych wiadomości: {{emailDays}} dni.
- Jednorazowe linki: najpóźniej w {{linkDays}} dzień po wygaśnięciu.
- Zgłoszenia treści: {{reportYears}} lata od decyzji.
- Kopie zapasowe: usunięte dane mogą w nich pozostać najwyżej {{backupDays}} dni.

Po usunięciu konta wpisy zostają w rejestrze organizacji, ale zamiast Twojej nazwy pokazują „Konto usunięte”.

## Twoje prawa

Na stronie [Twoje dane]({{baseUrl}}/account/data) pobierzesz swoje dane, poprawisz je i usuniesz konto. Możesz też napisać na {{email}}, żeby:

- dostać dostęp do danych i ich kopię albo je przenieść;
- je poprawić, usunąć albo ograniczyć ich przetwarzanie;
- sprzeciwić się przetwarzaniu opartemu na uzasadnionym interesie.

Odpowiadamy najpóźniej w miesiąc. Możesz też złożyć skargę do Prezesa Urzędu Ochrony Danych Osobowych (uodo.gov.pl).

## Cookies i pamięć przeglądarki

- `JSESSIONID`: cookie sesji, potrzebne do logowania i ochrony formularzy. Znika po zamknięciu przeglądarki.
- `theme`: wybrany motyw, zapisywany w pamięci przeglądarki dopiero, gdy go przełączysz.

Oba są niezbędne do działania funkcji, z której korzystasz, dlatego nie pytamy o zgodę. Nie używamy cookies analitycznych ani reklamowych, a strony nie ładują niczego z obcych serwerów.
