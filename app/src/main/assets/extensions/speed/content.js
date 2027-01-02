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

  // ---------- Bảng hỏi cookie ----------
  const COOKIE_SEL = "#onetrust-consent-sdk,#onetrust-banner-sdk,#CybotCookiebotDialog,#CybotCookiebotDialogBodyUnderlay,.cc-window,.cc-banner," +
    "#cookie-law-info-bar,.cli-modal-backdrop,#cookie-notice,.cookie-notice,#cookieConsent,.cookie-consent,.cookie-banner,#cookie-banner," +
    ".cookies-banner,#didomi-host,#usercentrics-root,#qc-cmp2-container,.qc-cmp2-container,[id^='sp_message_container'],.fc-consent-root," +
    "#gdpr-cookie-message,.gdpr-banner,#truste-consent-track,#cmpbox,#cmpbox2,.osano-cm-window,#iubenda-cs-banner,.termly-styles-root," +
    "#hs-eu-cookie-confirmation,#cookiescript_injected,.cmplz-cookiebanner,#moove_gdpr_cookie_info_bar,.evidon-banner";
  function unlockScroll() {
    for (const el of [document.documentElement, document.body]) {
      if (!el) continue;
      if (getComputedStyle(el).overflow === "hidden" || getComputedStyle(el).overflowY === "hidden") el.style.setProperty("overflow", "auto", "important");
      if (getComputedStyle(el).position === "fixed") el.style.setProperty("position", "static", "important");
    }
  }
  function cookieBanners() {
    addStyle("__speedcookie", COOKIE_SEL + "{display:none!important}");
    const check = () => { if (document.querySelector(COOKIE_SEL)) unlockScroll(); };
    setTimeout(check, 1200); setTimeout(check, 3500);
  }

  // ---------- Khung quảng cáo bật lên che màn hình ----------
  function sameSite(h) {
    const me = location.hostname.replace(/^www\./, "");
    h = (h || "").replace(/^www\./, "");
    return !h || h === me || h.endsWith("." + me) || me.endsWith("." + h);
  }
  function hostIn(u) { try { return new URL(u, location.href).hostname; } catch (e) { return ""; } }
  const AD_WORDS = /quảng cáo|advertisement|sponsored|tài trợ|đóng quảng cáo|close ad|skip ad|bỏ qua quảng cáo/i;
  const AD_NAME = /(popup|pop-up|modal|overlay|interstitial|lightbox|float|promo|banner|(^|[-_ ])ads?([-_ ]|$)|(^|[-_ ])qc([-_ ]|$))/i;
  let hiddenCount = 0;
  function scanOverlays() {
    if (!document.body) return;
    const vw = innerWidth, vh = innerHeight;
    const cands = document.querySelectorAll("body > *, body > * > *");
    let hid = false;
    for (const el of cands) {
      if (el.dataset && el.dataset.speedKeep) continue;
      const cs = getComputedStyle(el);
      if (cs.position !== "fixed" && cs.position !== "sticky") continue;
      if (cs.display === "none" || cs.visibility === "hidden" || parseFloat(cs.opacity) === 0) continue;
      const r = el.getBoundingClientRect();
      const w = Math.max(0, Math.min(r.right, vw) - Math.max(r.left, 0)), h = Math.max(0, Math.min(r.bottom, vh) - Math.max(r.top, 0));
      if (w * h < 2000) continue;
      // giữ lại hộp đăng nhập, biểu mẫu, trình phát video, thanh điều hướng của trang
      if (el.querySelector("input[type=password],input[type=email],textarea,select,video") || el.matches("header,nav")) { el.dataset.speedKeep = "1"; continue; }
      const frames = [...el.querySelectorAll("iframe")];
      const adFrame = frames.some(f => { const fh = hostIn(f.src); return fh && !sameSite(fh) && !/youtube|vimeo|google\.com\/maps|facebook\.com\/plugins|recaptcha|hcaptcha|cloudflare/.test(f.src); });
      const links = [...el.querySelectorAll("a[href]")];
      const adLink = links.some(a => !sameSite(hostIn(a.href)) && (a.target === "_blank" || a.querySelector("img")));
      const name = AD_NAME.test(String(el.id || "") + " " + String(typeof el.className === "string" ? el.className : ""));
      const words = AD_WORDS.test((el.innerText || "").slice(0, 400));
      const big = w * h > vw * vh * 0.3;
      const z = parseInt(cs.zIndex) || 0;
      if (adFrame || (adLink && (name || words)) || (words && (big || z >= 999)) || (big && name && adLink)) {
        el.style.setProperty("display", "none", "important");
        hid = true; hiddenCount++;
      }
    }
    if (hid) unlockScroll();
  }
  function popupGuard() {
    let pending = false, until = Date.now() + 30000;
    const run = () => { pending = false; try { scanOverlays(); } catch (e) {} };
    const later = (ms) => { if (!pending) { pending = true; setTimeout(run, ms); } };
    if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", () => later(300)); else later(300);
    addEventListener("load", () => later(500));
    setTimeout(() => later(0), 2500); setTimeout(() => later(0), 6000);
    const start = () => {
      if (!document.body) return;
      const mo = new MutationObserver(() => { if (Date.now() > until) { mo.disconnect(); return; } later(900); });
      mo.observe(document.body, { childList: true, subtree: false });
    };
    if (document.body) start(); else document.addEventListener("DOMContentLoaded", start);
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

  // Dịch trang bằng Google Dịch ngay trên trang (script chạy trong trang), rồi báo kết quả cho trình duyệt
  function translatedNow() { return /\btranslated-(ltr|rtl)\b/.test(document.documentElement.className); }
  function translatePage(code) {
    try {
      const s = document.createElement("script");
      s.textContent = code;
      (document.head || document.documentElement).appendChild(s);
      s.remove();
    } catch (e) { }
    let n = 0;
    const iv = setInterval(() => {
      const ok = translatedNow();
      if (ok || ++n >= 24) { clearInterval(iv); if (port) port.postMessage({ t: "translated", ok: ok }); }
    }, 500);
  }
  function reportLang() { if (port) port.postMessage({ t: "lang", lang: document.documentElement.lang || "", tr: translatedNow() }); }
  if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", reportLang, { once: true });
  else reportLang();

  if (port) {
    port.onMessage.addListener(m => {
      if (m && m.cmd === "reader") port.postMessage({ t: "reader", data: reader() });
      if (m && m.cmd === "video" && typeof m.c === "string") window.postMessage("__speedVid:" + m.c, "*");
      if (m && m.cmd === "translate" && typeof m.code === "string") translatePage(m.code);
      if (m && m.cmd === "lang") port.postMessage({ t: "lang", lang: document.documentElement.lang || "", tr: translatedNow() });
    });
  }
  browser.runtime.onMessage.addListener(m => {
    if (m && m.t === "count" && port) port.postMessage({ t: "count", n: m.n });
  });

  // Trang Captcha / xác minh chống bot: không can thiệp gì
  const CAPTCHA_PAGE = /(^|\.)(hcaptcha\.com|recaptcha\.net|challenges\.cloudflare\.com|arkoselabs\.com|geetest\.com|captcha-delivery\.com)$/.test(location.hostname)
    || /\/(recaptcha|cdn-cgi\/challenge-platform)\//.test(location.pathname);

  browser.runtime.sendMessage({ t: "state", host: location.hostname }).then(s => {
    if (!s || CAPTCHA_PAGE) return;
    if (s.cookies) cookieBanners();
    if (s.popup) popupGuard();
    if (port) port.postMessage({ t: "count", n: s.n || 0 });
    if (s.on) {
      addStyle("__speedcss", COSMETIC);
      if (/(^|\.)youtube\.com$/.test(location.hostname)) youtube();
    }
  }).catch(() => {});
})();
