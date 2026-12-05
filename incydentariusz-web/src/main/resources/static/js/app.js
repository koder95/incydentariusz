// Interakcje bez frameworka (zgodne z CSP: brak inline JS i eval).
//  - [data-menu-toggle="id"]  pokazuje/ukrywa element (menu mobilne)
//  - [data-dialog-open="id"]  otwiera <dialog id="id"> jako modal
//  - <details data-dropdown>  zamyka się po kliknięciu poza nim i klawiszem Escape
//  - form[data-mock]          makieta: blokuje wysłanie i pokazuje komunikat
(function () {
  function toast(message) {
    var el = document.createElement("div");
    el.className = "toast";
    el.setAttribute("role", "status");
    el.textContent = message;
    document.body.appendChild(el);
    setTimeout(function () {
      el.remove();
    }, 3500);
  }

  document.addEventListener("click", function (event) {
    var toggle = event.target.closest("[data-menu-toggle]");
    if (toggle) {
      var target = document.getElementById(toggle.getAttribute("data-menu-toggle"));
      if (target) {
        var hidden = target.classList.toggle("hidden");
        toggle.setAttribute("aria-expanded", String(!hidden));
      }
      return;
    }

    var opener = event.target.closest("[data-dialog-open]");
    if (opener) {
      var dialog = document.getElementById(opener.getAttribute("data-dialog-open"));
      if (dialog && dialog.showModal) dialog.showModal();
      return;
    }

    document.querySelectorAll("details[data-dropdown][open]").forEach(function (details) {
      if (!details.contains(event.target)) details.removeAttribute("open");
    });
  });

  document.addEventListener("keydown", function (event) {
    if (event.key !== "Escape") return;
    document.querySelectorAll("details[data-dropdown][open]").forEach(function (details) {
      details.removeAttribute("open");
    });
  });

  document.addEventListener("submit", function (event) {
    var form = event.target;
    var submitter = event.submitter;
    if (submitter && submitter.getAttribute("formmethod") === "dialog") return;
    if (form.hasAttribute("data-mock")) {
      event.preventDefault();
      var dialog = form.closest("dialog");
      if (dialog) dialog.close();
      toast(form.getAttribute("data-mock") || "Makieta: zapis będzie dostępny w kolejnym etapie.");
    }
  });
})();
