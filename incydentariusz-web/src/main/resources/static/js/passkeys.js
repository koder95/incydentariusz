// Klucze dostępu (WebAuthn) dla stron /login/passkey i /account/security. Format żądań odpowiada endpointom
// Spring Security: /webauthn/register/options, /webauthn/register,
// /webauthn/authenticate/options i /login/webauthn.
(() => {
  const root = document.querySelector("[data-passkey]");
  if (!root) {
    return;
  }
  const errorBox = root.querySelector("[data-passkey-error]");
  const headers = {
    "Content-Type": "application/json",
    [root.dataset.csrfHeader]: root.dataset.csrfToken,
  };

  const decode = (value) => {
    const base64 = value.replace(/-/g, "+").replace(/_/g, "/");
    const padded = base64 + "=".repeat((4 - (base64.length % 4)) % 4);
    return Uint8Array.from(atob(padded), (c) => c.charCodeAt(0)).buffer;
  };
  const encode = (buffer) =>
    btoa(String.fromCharCode(...new Uint8Array(buffer)))
      .replace(/\+/g, "-")
      .replace(/\//g, "_")
      .replace(/=+$/, "");

  async function post(url, body) {
    const response = await fetch(url, {
      method: "POST",
      headers,
      credentials: "same-origin",
      body: body === undefined ? undefined : JSON.stringify(body),
    });
    if (!response.ok) {
      throw new Error(`Serwer odpowiedział kodem ${response.status}.`);
    }
    return response.json();
  }

  async function authenticate() {
    const options = await post("/webauthn/authenticate/options");
    const credential = await navigator.credentials.get({
      publicKey: {
        ...options,
        challenge: decode(options.challenge),
        allowCredentials: (options.allowCredentials || []).map((c) => ({ ...c, id: decode(c.id) })),
      },
    });
    const { response } = credential;
    const result = await post("/login/webauthn", {
      id: credential.id,
      rawId: encode(credential.rawId),
      response: {
        authenticatorData: encode(response.authenticatorData),
        clientDataJSON: encode(response.clientDataJSON),
        signature: encode(response.signature),
        userHandle: response.userHandle ? encode(response.userHandle) : undefined,
      },
      credType: credential.type,
      clientExtensionResults: credential.getClientExtensionResults(),
      authenticatorAttachment: credential.authenticatorAttachment,
    });
    if (!result.authenticated) {
      throw new Error("Klucz nie został przyjęty.");
    }
    window.location.assign(result.redirectUrl || "/");
  }

  async function register(label) {
    const options = await post("/webauthn/register/options");
    const credential = await navigator.credentials.create({
      publicKey: {
        ...options,
        user: { ...options.user, id: decode(options.user.id) },
        challenge: decode(options.challenge),
        excludeCredentials: (options.excludeCredentials || []).map((c) => ({ ...c, id: decode(c.id) })),
      },
    });
    const { response } = credential;
    const result = await post("/webauthn/register", {
      publicKey: {
        credential: {
          id: credential.id,
          rawId: encode(credential.rawId),
          response: {
            attestationObject: encode(response.attestationObject),
            clientDataJSON: encode(response.clientDataJSON),
            transports: response.getTransports ? response.getTransports() : [],
          },
          type: credential.type,
          clientExtensionResults: credential.getClientExtensionResults(),
          authenticatorAttachment: credential.authenticatorAttachment,
        },
        label,
      },
    });
    if (!result.success) {
      throw new Error("Nie udało się zapisać klucza.");
    }
  }

  function run(button, action) {
    button.addEventListener("click", async () => {
      errorBox.classList.add("hidden");
      button.disabled = true;
      try {
        if (!window.PublicKeyCredential) {
          throw new Error("Ta przeglądarka nie obsługuje kluczy dostępu.");
        }
        await action();
      } catch (error) {
        const cancelled = error && error.name === "NotAllowedError";
        const known = error && error.name === "InvalidStateError";
        errorBox.textContent = cancelled
          ? "Operacja przerwana albo czas minął. Spróbuj ponownie."
          : known
            ? "To urządzenie ma już klucz dostępu do tego konta. Użyj innego."
            : `Nie udało się: ${error.message}`;
        errorBox.classList.remove("hidden");
        button.disabled = false;
      }
    });
  }

  const authenticateButton = root.querySelector("[data-passkey-authenticate]");
  if (authenticateButton) {
    run(authenticateButton, authenticate);
  }
  const registerButton = root.querySelector("[data-passkey-register]");
  if (registerButton) {
    const label = root.querySelector("[data-passkey-label]");
    run(registerButton, async () => {
      const name = label.value.trim();
      if (!name) {
        throw new Error("Podaj nazwę klucza.");
      }
      await register(name);
      if (registerButton.dataset.passkeyRegister === "reload") {
        // Kolejny klucz w ustawieniach konta: lista go pokaże.
        window.location.reload();
        return;
      }
      // Nowy klucz od razu potwierdza bieżące logowanie.
      await authenticate();
    });
  }
})();
