// Speed Browser Lite — script chèn vào trang (chạy 1 lần mỗi trang)
(function (cfg) {
  "use strict";
  if (window.top !== window || window.__speedLite) return;
  window.__speedLite = 1;
  const CAPTCHA_PAGE = /(^|\.)(hcaptcha\.com|recaptcha\.net|challenges\.cloudflare\.com|arkoselabs\.com|geetest\.com|captcha-delivery\.com)$/.test(location.hostname)
    || /\/(recaptcha|cdn-cgi\/challenge-platform)\//.test(location.pathname);

  function addStyle(id, css) {
    if (document.getElementById(id)) return;
    const s = document.createElement("style");
    s.id = id; s.textContent = css;
    (document.head || document.documentElement).appendChild(s);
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


  // ---------- Mật khẩu: bắt khi đăng nhập, điền khi mở lại ----------
  function pwFields() {
    return Array.from(document.querySelectorAll("input[type=password]")).filter(i => !i.disabled && (i.offsetParent !== null || i.getClientRects().length));
  }
  function userFor(p) {
    const scope = p.form || document;
    const ins = Array.from(scope.querySelectorAll("input"));
    const idx = ins.indexOf(p);
    for (let i = idx - 1; i >= 0; i--) {
      const t = (ins[i].type || "text").toLowerCase();
      if ((t === "text" || t === "email" || t === "tel") && !ins[i].disabled) return ins[i];
    }
    return scope.querySelector("input[autocomplete=username],input[type=email],input[name*=user i],input[name*=email i],input[name*=login i],input[id*=user i],input[id*=email i]")
      || document.querySelector("input[autocomplete=username],input[type=email]");
  }
  let lastUser = "";
  function rememberUser() {
    const u = document.querySelector("input[type=email],input[autocomplete=username],input[name=identifier],input[name*=user i],input[name*=email i]");
    if (u && u.value) lastUser = u.value;
  }
  let lastSent = "";
  function capture() {
    const p = pwFields().find(x => x.value);
    if (!p) return;
    const u = userFor(p);
    const user = (u && u.value) || lastUser || "";
    const key = user + "\u0000" + p.value;
    if (key === lastSent) return;
    lastSent = key;
    try { SpeedPw.save(user, p.value); } catch (e) {}
  }
  function setVal(el, v) {
    if (!el) return;
    const d = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value");
    d.set.call(el, v);
    el.dispatchEvent(new Event("input", { bubbles: true }));
    el.dispatchEvent(new Event("change", { bubbles: true }));
  }
  window.__speedFill = function (user, pass) {
    const ps = pwFields();
    if (ps.length) {
      const u = userFor(ps[0]);
      if (user && u && !u.value) setVal(u, user);
      setVal(ps[0], pass);
    } else {
      const u = document.querySelector("input[type=email],input[autocomplete=username],input[name=identifier]");
      if (u && user && !u.value) setVal(u, user);
    }
  };
  function initPasswords() {
    document.addEventListener("submit", capture, true);
    document.addEventListener("click", e => {
      rememberUser();
      const b = e.target && e.target.closest && e.target.closest("button,input[type=submit],input[type=button],[role=button],a");
      if (b && pwFields().some(x => x.value)) setTimeout(capture, 0);
    }, true);
    document.addEventListener("keydown", e => {
      if (e.key === "Enter") { rememberUser(); if (e.target && e.target.type === "password") capture(); }
    }, true);
    addEventListener("pagehide", capture);
    let asked = false;
    const ask = () => { if (asked) return; if (pwFields().length) { asked = true; try { SpeedPw.ready(); } catch (e) {} } };
    ask();
    if (!asked && document.documentElement) {
      const mo = new MutationObserver(() => { ask(); if (asked) mo.disconnect(); });
      mo.observe(document.documentElement, { childList: true, subtree: true });
      setTimeout(() => mo.disconnect(), 60000);
    }
  }

  if (CAPTCHA_PAGE) return;
  if (cfg.cookies) cookieBanners();
  if (cfg.popup) popupGuard();
  if (cfg.pw && typeof SpeedPw !== "undefined") initPasswords();
})
