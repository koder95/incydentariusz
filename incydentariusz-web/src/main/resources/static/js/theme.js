// Motyw jasny/ciemny: zapis w localStorage, domyślnie wg prefers-color-scheme.
// Ładowany w <head>, żeby uniknąć mignięcia złego motywu.
(function () {
  var key = "theme";
  var root = document.documentElement;
  var stored = localStorage.getItem(key);
  var dark = stored ? stored === "dark" : window.matchMedia("(prefers-color-scheme: dark)").matches;
  root.classList.toggle("dark", dark);

  document.addEventListener("DOMContentLoaded", function () {
    document.querySelectorAll("[data-theme-toggle]").forEach(function (button) {
      button.addEventListener("click", function () {
        var nowDark = root.classList.toggle("dark");
        localStorage.setItem(key, nowDark ? "dark" : "light");
      });
    });
  });
})();
