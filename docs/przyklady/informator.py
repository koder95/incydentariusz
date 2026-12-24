#!/usr/bin/env python3
"""Najmniejszy informator Incydentariusza: jeden przebieg synchronizacji z centralą.

Wymaga Pythona 3.10+ i biblioteki cryptography. Opis protokołu: docs/INSTRUKCJA-PROGRAMISTY.md.

    export INCYDENTARIUSZ_INFORMANT_TOKEN=inf_...
    python3 informator.py incydenty.json

incydenty.json to obiekt {"INC-FIRMA-WEB-2026-0001": {treść incydentu bez pola revision}, ...}.
Obok powstaje stan.json. Nie usuwaj go: są w nim numery rewizji i przyjęte zgłoszenia.
"""

import base64
import hashlib
import json
import os
import secrets
import sys
import urllib.error
import urllib.request
from datetime import datetime, timedelta, timezone
from pathlib import Path
from urllib.parse import urlencode

from cryptography.exceptions import InvalidSignature
from cryptography.hazmat.primitives.serialization import load_der_public_key

CENTRAL = os.environ.get("INCYDENTARIUSZ_CENTRAL_URL") or "https://incydenty.koder95.pl"
BASE = "/api/federation/v1"
# Klucz główny właściciela centrali. Nie pobieraj go z sieci ani z ustawień: to na nim opiera się
# całe zaufanie do centrali.
ROOT_KEY = "MCowBQYDK2VwAyEAEknNHj8EWz-HUwXgzG23Sh-nCN5Mh9KWlmF_DmQ3oro"
MAX_BODY = 10 * 1024 * 1024


class Untrusted(Exception):
    """Odpowiedzi nie podpisała oficjalna centrala. Jej treści nie wolno użyć."""


class Unavailable(Exception):
    """Centrala nie odpowiada albo odmawia; warto spróbować później."""


def b64(text):
    return base64.urlsafe_b64decode(text + "=" * (-len(text) % 4))


def verify(key, purpose, data, signature):
    try:
        load_der_public_key(b64(key)).verify(b64(signature), purpose.encode() + b"\0" + data)
    except (InvalidSignature, ValueError) as e:
        raise Untrusted("Zły podpis centrali.") from e


def check_authorization(encoded, known):
    """Sprawdza upoważnienie centrali i zwraca jej klucz roboczy."""
    parts = encoded.split(".")
    if len(parts) != 2:
        raise Untrusted("Uszkodzone upoważnienie centrali.")
    data = b64(parts[0])
    verify(ROOT_KEY, "incydentariusz-central-authorization-v1", data, parts[1])
    issued, valid_until, key = data.decode().split("\n")
    now = datetime.now(timezone.utc)
    if now >= instant(valid_until):
        raise Untrusted("Upoważnienie centrali wygasło.")
    if instant(issued) > now + timedelta(hours=1):
        raise Untrusted("Upoważnienie centrali ma datę z przyszłości.")
    if known and known != encoded:
        # Nowsze upoważnienie unieważnia wszystkie starsze.
        known_issued = b64(known.split(".")[0]).decode().split("\n")[0]
        if instant(issued) <= instant(known_issued):
            raise Untrusted("Upoważnienie centrali jest unieważnione.")
    return key


def instant(text):
    return datetime.fromisoformat(text.replace("Z", "+00:00"))


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None  # Przekierowanie wysłałoby token pod inny adres.


class Central:
    def __init__(self, token, state):
        self.token = token
        self.state = state
        self.http = urllib.request.build_opener(NoRedirect)

    def call(self, method, path, content=None, authenticated=True):
        """Zwraca (status, treść, nagłówki) po sprawdzeniu podpisu."""
        nonce = secrets.token_urlsafe(24)
        headers = {"Accept": "application/json", "Incydentariusz-Nonce": nonce}
        body = None
        if content is not None:
            body = json.dumps(content).encode()
            headers["Content-Type"] = "application/json"
        if authenticated:
            headers["Authorization"] = "Bearer " + self.token
        request = urllib.request.Request(
            CENTRAL + BASE + path, data=body, headers=headers, method=method
        )
        try:
            response = self.http.open(request, timeout=20)
        except urllib.error.HTTPError as e:
            response = e  # Odmowy centrali też są podpisane.
        except OSError as e:
            raise Unavailable("Centrala nie odpowiada.") from e
        with response:
            raw = response.read(MAX_BODY + 1)
        if len(raw) > MAX_BODY:
            raise Unavailable("Odpowiedź centrali jest za duża.")

        authorization = response.headers.get("Incydentariusz-Authorization")
        signature = response.headers.get("Incydentariusz-Signature")
        if not authorization or not signature:
            raise Untrusted(f"HTTP {response.status} bez podpisu centrali.")
        key = check_authorization(authorization, self.state.get("authorization"))
        signed = f"{method}\n{BASE + path}\n{nonce}\n{response.status}\n".encode() + raw
        verify(key, "incydentariusz-central-message-v1", signed, signature)
        self.state["authorization"] = authorization

        if response.status == 401:
            raise Unavailable("Centrala odrzuciła token albo informator nie jest aktywny.")
        if response.status >= 500:
            raise Unavailable(f"Błąd centrali: HTTP {response.status}.")
        return response.status, json.loads(raw), response.headers


def send(central, state, organizations, incidents):
    """Wysyła incydenty, których treść się zmieniła."""
    sent = state.setdefault("sent", {})
    for number, content in incidents.items():
        if content["organization"] not in organizations:
            print(f"{number}: centrala nie przypisała nam tej organizacji, czeka")
            continue
        # Zerwanych powiązań nie wysyłamy ponownie.
        severed = state.get("severed", {}).get(number, [])
        affected = [a for a in content.get("affected", []) if a["reference"] not in severed]
        content = {**content, "affected": affected}
        digest = hashlib.sha256(json.dumps(content, sort_keys=True).encode()).hexdigest()
        last = sent.get(number, {"revision": 0})
        if last.get("digest") == digest:
            continue
        revision = last["revision"] + 1
        status, reply, _ = central.call(
            "PUT", "/incidents/" + number, {**content, "revision": revision}
        )
        if status == 200:
            sent[number] = {"revision": revision, "digest": digest}
            print(f"{number}: wysłano rewizję {revision}")
        else:
            print(f"{number}: centrala odmówiła, HTTP {status}: {reply['detail']}")


def accept(state, request, incidents):
    """Nadaje numer zgłoszeniu. To samo zgłoszenie zawsze dostaje ten sam numer."""
    drafts = state.setdefault("drafts", {})
    if request["id"] not in drafts:
        if request["group"] is None:
            # Odmowa wymaga przyczyny; podane grupy centrala pokaże przy poprawianiu.
            return {
                "publicId": None,
                "note": "Wybierz grupę incydentów.",
                "groups": [{"slug": "web", "name": "Serwisy WWW"}],
            }
        prefix = f"INC-{request['organization']}-{request['group']}-{datetime.now().year}".upper()
        counters = state.setdefault("counters", {})
        # Numeru nie wolno użyć ponownie, także numeru incydentu dodanego ręcznie do pliku.
        used = [int(n.rsplit("-", 1)[1]) for n in incidents if n.startswith(prefix + "-")]
        counters[prefix] = max([counters.get(prefix, 0), *used]) + 1
        drafts[request["id"]] = {
            "publicId": f"{prefix}-{counters[prefix]:04d}",
            # Szkic zostaje u nas do publikacji; do centrali wraca tylko numer.
            "details": request["details"],
            "detailsHidden": request["detailsHidden"],
        }
    return {"publicId": drafts[request["id"]]["publicId"], "note": None, "groups": []}


def synchronize(central, state, incidents, save):
    # Bez tokenu: fałszywa centrala niczego się nie dowie.
    central.call("GET", "/hello", authenticated=False)

    _, reply, headers = central.call("POST", "/sync")
    print(f"Połączono jako {reply['informant']}, organizacje: {reply['organizations']}")
    state["severed"] = {}
    for ruling in reply["rulings"]:
        if ruling["state"] == "SEVERED":
            state["severed"].setdefault(ruling["incident"], []).append(ruling["reference"])

    send(central, state, reply["organizations"], incidents)

    if headers.get("Incydentariusz-Pending-Requests", "0") != "0":
        _, page, _ = central.call("GET", "/requests")
        for request in page["requests"]:
            answer = accept(state, request, incidents)
            save()  # Numer musi być zapisany, zanim pozna go centrala.
            status, reply, _ = central.call("POST", "/requests/" + request["id"], answer)
            print(f"Zgłoszenie {request['id']}: {answer['publicId'] or 'odmowa'}, HTTP {status}")


def main():
    if len(sys.argv) != 2 or not os.environ.get("INCYDENTARIUSZ_INFORMANT_TOKEN"):
        sys.exit(__doc__)
    source = Path(sys.argv[1])
    state_file = source.with_name("stan.json")
    state = json.loads(state_file.read_text()) if state_file.exists() else {}

    def save():
        temporary = state_file.with_suffix(".tmp")
        temporary.write_text(json.dumps(state, indent=2, ensure_ascii=False))
        temporary.replace(state_file)

    central = Central(os.environ["INCYDENTARIUSZ_INFORMANT_TOKEN"], state)
    try:
        synchronize(central, state, json.loads(source.read_text()), save)
        # Cudze incydenty tylko wyświetlamy; nie zapisujemy ich u siebie.
        _, page, _ = central.call("GET", "/incidents?" + urlencode({"severity": "HIGH"}))
        for row in page["items"]:
            print(f"Inna instancja: {row['id']} {row['title']}")
    except (Untrusted, Unavailable) as e:
        sys.exit(f"Przerwano: {e}")
    finally:
        save()


if __name__ == "__main__":
    main()
