(function (tl) {
  "use strict";
  var d = document;
  function setCookie(v) {
    var exp = v ? "" : "; expires=Thu, 01 Jan 1970 00:00:00 GMT";
    var parts = location.hostname.split(".");
    d.cookie = "googtrans=" + v + "; path=/" + exp;
    for (var i = 0; i < parts.length - 1; i++) d.cookie = "googtrans=" + v + "; path=/; domain=." + parts.slice(i).join(".") + exp;
  }
  if (!tl) { setCookie(""); location.reload(); return; }
  setCookie("/auto/" + tl);
  if (!d.getElementById("__speed_gt_css")) {
    var st = d.createElement("style");
    st.id = "__speed_gt_css";
    st.textContent = "#__speed_gt,.goog-te-banner-frame,body>.skiptranslate,#goog-gt-tt,.goog-te-balloon-frame,.VIpgJd-ZVi9od-ORHb-OEVmcd,.VIpgJd-ZVi9od-aZ2wEe-wOHMyf{display:none!important}"
      + "html,body{top:0!important}.goog-text-highlight{background:none!important;box-shadow:none!important}";
    (d.head || d.documentElement).appendChild(st);
  }
  function pick() {
    var c = d.querySelector("select.goog-te-combo");
    if (!c || c.options.length < 2) return false;
    if (c.value !== tl) { c.value = tl; c.dispatchEvent(new Event("change")); }
    return true;
  }
  function retry() { var n = 0; var iv = setInterval(function () { if (pick() || ++n > 60) clearInterval(iv); }, 250); }
  if (window.google && google.translate && google.translate.TranslateElement && d.getElementById("__speed_gt")) { if (!pick()) retry(); return; }
  window.__speedGtInit = function () {
    try { new google.translate.TranslateElement({ pageLanguage: "auto", autoDisplay: false }, "__speed_gt"); } catch (e) { }
    retry();
  };
  if (!d.getElementById("__speed_gt")) {
    var div = d.createElement("div");
    div.id = "__speed_gt";
    (d.body || d.documentElement).appendChild(div);
  }
  var sc = d.createElement("script");
  sc.src = "https://translate.google.com/translate_a/element.js?cb=__speedGtInit";
  (d.head || d.documentElement).appendChild(sc);
})
