/* Nova v8.5 bridge to the existing Android RouterOS Binary API. */
(function (g) {
  "use strict";
  const android = g.Android;
  g.NovaShareBridge = {
    vibrate(ms) {
      try { if (android && typeof android.vibrate === "function") android.vibrate(Math.max(5, Math.min(40, Number(ms) || 14))); } catch (_) {}
    },
    shareText(text) {
      try { if (android && typeof android.shareText === "function") android.shareText("Nova v8.5", String(text || "")); } catch (_) {}
    },
    shareImageBase64(dataUrl, fileName, caption) {
      try {
        if (android && typeof android.shareImageBase64 === "function") {
          android.shareImageBase64("Nova v8.5", String(dataUrl || ""), String(caption || ""));
        }
      } catch (_) {}
    }
  };
  const NV = g.NovaExclusive;
  if (!NV) {
    console.error("Nova v8.5 core did not load");
    return;
  }
  NV.init({
    routerRequest: (method, path, body) => {
      if (typeof g.NovaRouterRequest !== "function") throw new Error("محرك الاتصال الأصلي غير جاهز");
      return g.NovaRouterRequest(method, path, body);
    },
    onRefreshSubscribers: () => {
      if (typeof g.NovaRefreshSubscribers === "function") return g.NovaRefreshSubscribers();
    },
    onShareText: text => g.NovaShareBridge.shareText(text),
    onShareImageBase64: (dataUrl, fileName, caption) =>
      g.NovaShareBridge.shareImageBase64(dataUrl, fileName, caption)
  });
  g.NovaExclusiveReady = true;
})(window);
