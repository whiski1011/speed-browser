/* Speed Browser – điều khiển video (tua, tốc độ, kiểu hiển thị) cho mọi khung trang, kể cả trình phát nhúng iframe. */
(function () {
  "use strict";
  if (window.__speedVidInit) return;
  window.__speedVidInit = true;
  var PREFIX = "__speedVid:";
  var userRate = 1, fit = "", boosted = false;
  function bridge() { try { return (typeof window.SpeedVid === "object" && window.SpeedVid) ? window.SpeedVid : null; } catch (e) { return null; } }

  function fsEl() { return document.fullscreenElement || document.webkitFullscreenElement || null; }
  function all() { return Array.prototype.slice.call(document.getElementsByTagName("video")); }
  function pick() {
    var list = all();
    if (!list.length) return null;
    var f = fsEl();
    if (f) {
      if (f.tagName === "VIDEO") return f;
      var inner = f.getElementsByTagName("video");
      if (inner.length) return inner[0];
    }
    var best = null, score = -1;
    for (var i = 0; i < list.length; i++) {
      var v = list[i], r = v.getBoundingClientRect(), a = Math.max(1, r.width * r.height);
      if (!v.paused) a *= 8;
      if (v.duration > 0) a *= 2;
      if (a > score) { score = a; best = v; }
    }
    return best;
  }
  function worthy(v) { return v && v.duration > 0 && (!v.paused || fsEl() || v.currentTime > 0); }
  function setFit(v, mode) {
    if (!v) return;
    if (!mode) v.style.removeProperty("object-fit");
    else v.style.setProperty("object-fit", mode, "important");
  }
  function apply(c) {
    var v = pick();
    if (worthy(v)) {
      switch (c.op) {
        case "seek":
          var t = v.currentTime + c.d;
          if (isFinite(v.duration)) t = Math.min(t, v.duration - 0.5);
          v.currentTime = Math.max(0, t);
          break;
        case "boost": // giữ để xem nhanh 2×
          if (c.on) { if (!boosted) { boosted = true; userRate = v.playbackRate || 1; } v.playbackRate = 2; if (v.paused) v.play(); }
          else if (boosted) { boosted = false; v.playbackRate = userRate; }
          break;
        case "rate":
          userRate = c.r;
          var vs = all();
          for (var i = 0; i < vs.length; i++) vs[i].playbackRate = c.r;
          break;
        case "fit":
          fit = c.m;
          var ws = all();
          for (var k = 0; k < ws.length; k++) setFit(ws[k], fit);
          break;
        case "toggle":
          if (v.paused) v.play(); else v.pause();
          break;
        case "pause":
          v.pause();
          break;
      }
    }
    var fr = document.getElementsByTagName("iframe");
    for (var j = 0; j < fr.length; j++) {
      try { fr[j].contentWindow.postMessage(PREFIX + JSON.stringify(c), "*"); } catch (e) { }
    }
  }
  window.addEventListener("message", function (e) {
    if (typeof e.data !== "string" || e.data.indexOf(PREFIX) !== 0) return;
    if (e.source !== window && e.source !== window.parent) return;
    var c;
    try { c = JSON.parse(e.data.slice(PREFIX.length)); } catch (x) { return; }
    if (c && typeof c.op === "string") apply(c);
  }, true);

  // giữ tốc độ / kiểu hiển thị đã chọn khi trang đổi tập hoặc tải video mới
  document.addEventListener("loadedmetadata", function (e) {
    var v = e.target;
    if (!v || v.tagName !== "VIDEO") return;
    if (userRate !== 1 && !boosted) v.playbackRate = userRate;
    if (fit) setFit(v, fit);
  }, true);

  // Báo cho trình duyệt (bản WebView): đang phát video không, kích thước video khi toàn màn hình
  function report() {
    var b = bridge(); if (!b) return;
    var vs = all(), on = false;
    for (var i = 0; i < vs.length; i++) if (!vs[i].paused && !vs[i].ended && vs[i].readyState > 2) on = true;
    try { b.playing(on); } catch (x) { }
  }
  ["play", "playing", "pause", "ended", "emptied"].forEach(function (n) { document.addEventListener(n, report, true); });
  function sendSize(v) { var b = bridge(); if (b && v && v.videoWidth > 0) { try { b.fs(v.videoWidth, v.videoHeight); } catch (x) { } } }
  function onFs() {
    if (!fsEl() || !bridge()) return;
    var v = pick();
    if (!v) return;
    if (v.videoWidth > 0) sendSize(v);
    else v.addEventListener("loadedmetadata", function () { sendSize(v); }, { once: true });
  }
  document.addEventListener("fullscreenchange", onFs, true);
  document.addEventListener("webkitfullscreenchange", onFs, true);
})();
