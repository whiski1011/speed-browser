"use strict";
(function () {
  if (window.top !== window) return;
  let port = null;
  try { port = browser.runtime.connectNative("speed"); } catch (e) {}

  const COSMETIC = "ins.adsbygoogle,.adsbygoogle,[id^='google_ads_'],[id^='div-gpt-ad'],[data-ad-slot],[data-google-query-id]," +
    "iframe[src*='doubleclick.net'],iframe[src*='googlesyndication'],iframe[id^='google_ads_iframe'],.ad-banner,.ads-banner," +
    ".banner-ads,.advertisement,.ad-container,.ad-slot,.adsbox,.sponsored-ad,[aria-label='Advertisement'],.banner-qc,.qc-banner,.box-qc," +
    "a[href*='//ad.doubleclick'],div[id^='adm-'],div[class^='admicro'],div[id^='admzone'],.taboola,#taboola-below-article-thumbnails," +
    ".OUTBRAIN,[id^='outbrain'],ytm-promoted-sparkles-web-renderer,ytm-companion-ad-renderer,ad-slot-renderer,ytd-ad-slot-renderer," +
    "ytm-promoted-video-renderer{display:none!important}";

  function addStyle(id, css) {
    if (document.getElementById(id)) return;
    const s = document.createElement("style");
    s.id = id; s.textContent = css;
    (document.head || document.documentElement).appendChild(s);
  }

  function youtube() {
    setInterval(() => {
      try {
        const b = document.querySelector(".ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-skip-ad-button,.ytp-ad-skip-button-container button");
        if (b) b.click();
        const p = document.querySelector(".ad-showing");
        if (p) { const v = p.querySelector("video"); if (v && isFinite(v.duration) && v.duration > 0) v.currentTime = v.duration; }
      } catch (e) {}
    }, 400);
  }

  // Làm tối trang chưa có giao diện tối (đảo màu thông minh, giữ nguyên ảnh/video)
  function luminance(c) {
    const m = c && c.match(/\d+(\.\d+)?/g);
    if (!m || m.length < 3) return 1;
    if (m.length >= 4 && parseFloat(m[3]) === 0) return -1;
    return (0.299 * m[0] + 0.587 * m[1] + 0.114 * m[2]) / 255;
  }
  function darken() {
    const run = () => {
      const html = document.documentElement, body = document.body;
      if (!body) return;
      let l = luminance(getComputedStyle(body).backgroundColor);
      if (l < 0) l = luminance(getComputedStyle(html).backgroundColor);
      if (l < 0) l = 1; // trong suốt = nền trắng
      if (l > 0.6) {
        addStyle("__speeddark",
          "html{filter:invert(.92) hue-rotate(180deg)!important;background:#fff!important}" +
          "img,video,picture,canvas,iframe,svg image,[style*='background-image'],embed,object{filter:invert(1) hue-rotate(180deg)!important}");
      }
    };
    if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", run); else run();
  }

  function reader() {
    function e(s) { return s.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;"); }
    const r = document.querySelector("article") || document.querySelector("[itemprop=articleBody]") ||
      document.querySelector(".fck_detail,.singular-content,.detail-content,.article-content,.post-content,.entry-content") ||
      document.querySelector("main") || document.body;
    let o = "", n = 0;
    const els = r.querySelectorAll("h1,h2,h3,p,img,blockquote,figcaption");
    for (const x of els) {
      const g = x.tagName.toLowerCase();
      if (g === "img") {
        const s = x.currentSrc || x.src || x.getAttribute("data-src");
        if (s && s.indexOf("data:") !== 0 && (x.naturalWidth || x.width) > 160) o += '<img src="' + e(s) + '">';
        continue;
      }
      const t = (x.innerText || "").trim();
      if (!t) continue;
      if (g === "p" && t.length < (r === document.body ? 60 : 2)) continue;
      o += "<" + g + ">" + e(t) + "</" + g + ">";
      n += t.length;
    }
    return { t: document.title, h: o, n: n, u: location.href };
  }

  if (port) {
    port.onMessage.addListener(m => {
      if (m && m.cmd === "reader") port.postMessage({ t: "reader", data: reader() });
    });
  }
  browser.runtime.onMessage.addListener(m => {
    if (m && m.t === "count" && port) port.postMessage({ t: "count", n: m.n });
  });

  browser.runtime.sendMessage({ t: "state", host: location.hostname }).then(s => {
    if (!s) return;
    if (port) port.postMessage({ t: "count", n: s.n || 0 });
    if (s.on) {
      addStyle("__speedcss", COSMETIC);
      if (/(^|\.)youtube\.com$/.test(location.hostname)) youtube();
    }
    if (s.dark) darken();
  }).catch(() => {});
})();
