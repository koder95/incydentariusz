// Interakcje bez frameworka (zgodne z CSP: brak inline JS i eval).
//  - [data-menu-toggle="id"]  pokazuje/ukrywa element (menu mobilne)
//  - [data-dialog-open="id"]  otwiera <dialog id="id"> jako modal
//  - <dialog data-dialog-auto> otwiera się po wczytaniu strony (odrzucony formularz)
//  - <details data-dropdown>  zamyka się po kliknięciu poza nim i klawiszem Escape
//  - form[data-mock]          makieta: blokuje wysłanie i pokazuje komunikat
//  - form[data-incident-form] podgląd identyfikatora, filtr projektów wybranej organizacji i
//                             rodzaj danych przy kategorii wycieku
//  - [data-row-add="id"]     dodaje wiersz z <template id="id-template">; przyciski wiersza
//                             przesuwają go i usuwają
//  - input[data-max-bytes]   za duży plik jest zgłaszany przed wysłaniem
//  - input[data-suggest="url"] podpowiedzi z ?q= do powiązanej <datalist> (JSON: id, title)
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

  // Formularz incydentu: podgląd identyfikatora i projekty tylko wybranej organizacji.
  function syncIncidentForm(form) {
    var target = form.querySelector("[data-id-target]");
    if (!target || target.selectedIndex < 0) return;
    var option = target.options[target.selectedIndex];
    var preview = form.querySelector("[data-id-preview]");
    if (preview && !target.disabled) preview.textContent = option.getAttribute("data-id-prefix") + "____";
    var org = option.value.split("/")[0];
    var projects = form.querySelector("[data-project-select]");
    if (!projects) return;
    projects.querySelectorAll("optgroup[data-org]").forEach(function (group) {
      var match = group.getAttribute("data-org") === org;
      group.hidden = !match;
      group.disabled = !match;
    });
    var chosen = projects.options[projects.selectedIndex];
    if (chosen && chosen.parentElement.disabled) projects.value = "";
  }

  // Rodzaj danych tylko przy kategorii wycieku; wyłączony zestaw pól nie jest wysyłany.
  function syncLeakedData(form) {
    var section = form.querySelector("[data-leaked-data]");
    if (!section) return;
    var leak = form.querySelector("input[data-leak-category]:checked") !== null;
    section.disabled = !leak;
    section.classList.toggle("hidden", !leak);
  }

  document.querySelectorAll("form[data-incident-form]").forEach(function (form) {
    syncIncidentForm(form);
    syncLeakedData(form);
    form.addEventListener("change", function (event) {
      if (event.target.matches("[data-id-target]")) syncIncidentForm(form);
      if (event.target.name === "categories") syncLeakedData(form);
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

  var autoDialog = document.querySelector("dialog[data-dialog-auto]");
  if (autoDialog && autoDialog.showModal) autoDialog.showModal();

  // Lista kroków zadania; bez skryptu działają puste wiersze i czyszczenie treści.
  function showRowTools(root) {
    root.querySelectorAll("[data-row-tools], [data-row-add]").forEach(function (element) {
      element.hidden = false;
    });
  }
  showRowTools(document);

  document.addEventListener("click", function (event) {
    var button = event.target.closest("[data-row-add], [data-row-move], [data-row-remove]");
    if (!button) return;
    if (button.hasAttribute("data-row-add")) {
      var id = button.getAttribute("data-row-add");
      var list = document.getElementById(id);
      list.appendChild(document.getElementById(id + "-template").content.cloneNode(true));
      showRowTools(list);
      list.lastElementChild.querySelector("input:not([type=hidden])").focus();
      return;
    }
    var row = button.closest("[data-row]");
    if (button.hasAttribute("data-row-remove")) {
      row.remove();
      return;
    }
    if (button.getAttribute("data-row-move") === "up") {
      if (row.previousElementSibling) row.previousElementSibling.before(row);
    } else if (row.nextElementSibling) {
      row.nextElementSibling.after(row);
    }
    button.focus();
  });

  document.addEventListener("change", function (event) {
    var input = event.target;
    if (!input.matches || !input.matches("input[data-max-bytes]")) return;
    var max = Number(input.getAttribute("data-max-bytes"));
    var tooLarge = input.files.length > 0 && input.files[0].size > max;
    input.setCustomValidity(tooLarge ? "Plik jest za duży. Limit to " + max / 1048576 + " MB." : "");
    if (tooLarge) input.reportValidity();
  });

  var suggestTimer;
  document.addEventListener("input", function (event) {
    var input = event.target;
    if (!input.matches || !input.matches("input[data-suggest]")) return;
    var list = input.list;
    var query = input.value.trim();
    clearTimeout(suggestTimer);
    if (!list || query.length < 2) return;
    suggestTimer = setTimeout(function () {
      var url = input.getAttribute("data-suggest") + "?q=" + encodeURIComponent(query);
      fetch(url, { headers: { Accept: "application/json" }, credentials: "same-origin" })
        .then(function (response) {
          return response.ok ? response.json() : [];
        })
        .then(function (hits) {
          list.replaceChildren();
          hits.forEach(function (hit) {
            var option = document.createElement("option");
            option.value = hit.id;
            option.label = hit.title || "";
            list.appendChild(option);
          });
        })
        .catch(function () {});
    }, 250);
  });
})();
