"use strict";
// Speed Browser Shield — chặn quảng cáo/theo dõi theo tên miền ngay trong lõi Gecko.

const SOURCES = [
  "https://raw.githubusercontent.com/bigdargon/hostsVN/master/hosts",
  "https://raw.githubusercontent.com/AdAway/adaway.github.io/master/hosts.txt"
];
const URL_PATTERNS = ["/pagead/", "/adserver", "/ads/banner", "googleads.", "/adsbygoogle", "/doubleclick/",
  "/prebid", "/adframe", "/ad_banner", "/popunder", "/pop-under"];

// Dịch vụ Captcha / chống bot: KHÔNG BAO GIỜ chặn, để Captcha tải đủ và qua được ngay
const NEVER_BLOCK = ["recaptcha.net", "hcaptcha.com", "challenges.cloudflare.com", "turnstile.cloudflare.com", "arkoselabs.com",
  "funcaptcha.com", "geetest.com", "geevisit.com", "captcha-delivery.com", "friendlycaptcha.com", "mtcaptcha.com", "perimeterx.net",
  "px-cdn.net", "px-cloud.net", "awswaf.com", "token.awswaf.com"];
function neverBlock(h, url) {
  if (url && url.indexOf("/recaptcha/") >= 0) return true;
  for (const d of NEVER_BLOCK) if (h === d || h.endsWith("." + d)) return true;
  return false;
}

let hosts = new Set();
let cfg = { on: true, allow: new Set(), dark: false, popup: true, cookies: true };
const counts = {};        // tabId -> số mục đã chặn trên trang hiện tại
const pending = {};       // tabId -> hẹn giờ gửi số đếm
let totalDelta = 0;
let port = null;

function connect() {
  try {
    port = browser.runtime.connectNative("speed");
    port.onMessage.addListener(onAppMessage);
    port.onDisconnect.addListener(() => { port = null; setTimeout(connect, 1000); });
    port.postMessage({ t: "hello" });
    if (hosts.size) port.postMessage({ t: "hosts", n: hosts.size });
  } catch (e) { setTimeout(connect, 2000); }
}

function onAppMessage(m) {
  if (!m) return;
  if (m.t === "cfg") {
    cfg = { on: !!m.on, allow: new Set(m.allow || []), dark: !!m.dark, popup: m.popup !== false, cookies: m.cookies !== false };
  } else if (m.t === "check") {
    const h = (m.host || "").toLowerCase();
    port && port.postMessage({ t: "checkResult", id: m.id, ad: cfg.on && !neverBlock(h, "") && isAdHost(h) });
  } else if (m.t === "update") {
    updateLists().then(n => port && port.postMessage({ t: "updated", n }))
      .catch(() => port && port.postMessage({ t: "updated", n: -1 }));
  }
}

function parseHosts(text) {
  const s = new Set();
  for (const raw of text.split("\n")) {
    const line = raw.trim();
    if (!line || line[0] === "#") continue;
    const p = line.split(/\s+/);
    let d = p.length >= 2 && (p[0] === "0.0.0.0" || p[0] === "127.0.0.1") ? p[1] : (p.length === 1 ? p[0] : "");
    d = d.toLowerCase();
    if (!d || d === "localhost" || d.indexOf(".") < 0 || d === "t.co" || d === "bit.ly" || d === "goo.gl") continue;
    s.add(d);
  }
  return s;
}

async function loadLists() {
  try {
    const st = await browser.storage.local.get("hosts");
    if (st.hosts && st.hosts.length > 1000) { hosts = new Set(st.hosts); }
    else {
      const r = await fetch(browser.runtime.getURL("adhosts.txt"));
      hosts = parseHosts(await r.text());
    }
  } catch (e) {}
  if (port) port.postMessage({ t: "hosts", n: hosts.size });
}

async function updateLists() {
  const s = new Set();
  let ok = 0;
  for (const src of SOURCES) {
    try {
      const r = await fetch(src, { cache: "no-store" });
      if (!r.ok) continue;
      for (const d of parseHosts(await r.text())) s.add(d);
      ok++;
    } catch (e) {}
  }
  if (!ok || s.size < 1000) throw new Error("fail");
  hosts = s;
  await browser.storage.local.set({ hosts: Array.from(s) });
  if (port) port.postMessage({ t: "hosts", n: s.size });
  return s.size;
}

function isAdHost(h) {
  if (!h) return false;
  h = h.toLowerCase();
  for (;;) {
    if (hosts.has(h)) return true;
    const i = h.indexOf(".");
    if (i < 0) return false;
    h = h.slice(i + 1);
    if (h.indexOf(".") < 0) return false;
  }
}
function isAdUrl(u) { u = u.toLowerCase(); return URL_PATTERNS.some(p => u.indexOf(p) >= 0); }
function base(h) { return h && h.startsWith("www.") ? h.slice(4) : (h || ""); }
function hostOf(u) { try { return new URL(u).hostname; } catch (e) { return ""; } }

function bump(tabId) {
  totalDelta++;
  if (tabId < 0) return;
  counts[tabId] = (counts[tabId] || 0) + 1;
  if (pending[tabId]) return;
  pending[tabId] = setTimeout(() => {
    delete pending[tabId];
    browser.tabs.sendMessage(tabId, { t: "count", n: counts[tabId] || 0 }).catch(() => {});
  }, 350);
}

setInterval(() => {
  if (totalDelta && port) { port.postMessage({ t: "total", n: totalDelta }); totalDelta = 0; }
}, 1500);

browser.webRequest.onBeforeRequest.addListener(d => {
  if (d.type === "main_frame") { counts[d.tabId] = 0; return {}; }
  if (!cfg.on) return {};
  let top = d.documentUrl || d.originUrl || "";
  if (d.frameAncestors && d.frameAncestors.length) top = d.frameAncestors[d.frameAncestors.length - 1].url;
  const th = base(hostOf(top));
  if (th && cfg.allow.has(th)) return {};
  const h = hostOf(d.url);
  if (!h) return {};
  if (neverBlock(h, d.url)) return {};
  if (th && (h === th || h.endsWith("." + th))) return {};
  if (isAdHost(h) || isAdUrl(d.url)) { bump(d.tabId); return { cancel: true }; }
  return {};
}, { urls: ["<all_urls>"] }, ["blocking"]);

browser.tabs.onRemoved.addListener(id => { delete counts[id]; });

browser.runtime.onMessage.addListener((m, sender) => {
  if (m && m.t === "state") {
    const h = base(m.host || "");
    const allowed = cfg.allow.has(h);
    return Promise.resolve({ on: cfg.on && !allowed, dark: cfg.dark,
      popup: cfg.on && cfg.popup && !allowed, cookies: cfg.cookies && !allowed,
      n: sender.tab ? (counts[sender.tab.id] || 0) : 0 });
  }
});

loadLists();
connect();
