/* SENSEI Android runtime for the original Pocket TRADE ROBOT content controller.
 * This intentionally implements only local storage + an explicit native message bridge.
 * Vendor licensing, affiliate, remote-control and server-side trade authorization are not emulated.
 */
(() => {
  "use strict";
  if (globalThis.__SENSEI_CONTENT_RUNTIME__) return;
  globalThis.__SENSEI_CONTENT_RUNTIME__ = true;

  const PREFIX = "sensei.robot.content.";
  const storageListeners = new Set();
  const messageListeners = new Set();
  const pending = new Map();
  let sequence = 0;
  const clone = value => value == null ? value : JSON.parse(JSON.stringify(value));

  function readArea(area) {
    try {
      if (globalThis.SenseiStorage && typeof globalThis.SenseiStorage.getAll === "function") {
        return JSON.parse(globalThis.SenseiStorage.getAll(area) || "{}");
      }
    } catch (error) { console.warn("[SENSEI] native storage read failed", error); }
    const out = {};
    for (let i = 0; i < localStorage.length; i++) {
      const key = localStorage.key(i);
      if (!key || !key.startsWith(PREFIX + area + ".")) continue;
      try { out[key.slice((PREFIX + area + ".").length)] = JSON.parse(localStorage.getItem(key)); } catch (_) {}
    }
    return out;
  }
  function emitStorage(changes, area) {
    for (const listener of storageListeners) {
      try { listener(clone(changes), area); } catch (error) { console.warn("[SENSEI] storage listener", error); }
    }
  }
  function areaApi(area) {
    return {
      get(keys, callback) {
        const all = readArea(area);
        let result;
        if (keys == null) result = all;
        else if (typeof keys === "string") result = keys in all ? { [keys]: all[keys] } : {};
        else if (Array.isArray(keys)) result = Object.fromEntries(keys.filter(k => k in all).map(k => [k, all[k]]));
        else if (typeof keys === "object") result = Object.fromEntries(Object.entries(keys).map(([k, fallback]) => [k, k in all ? all[k] : fallback]));
        else result = {};
        const value = clone(result);
        if (typeof callback === "function") callback(value);
        return Promise.resolve(value);
      },
      set(items, callback) {
        const changes = {};
        for (const [key, value] of Object.entries(items || {})) {
          const storageKey = PREFIX + area + "." + key;
          const oldValue = readArea(area)[key];
          if (globalThis.SenseiStorage && typeof globalThis.SenseiStorage.put === "function") globalThis.SenseiStorage.put(area, key, JSON.stringify(value));\n          else localStorage.setItem(storageKey, JSON.stringify(value));
          changes[key] = { oldValue: clone(oldValue), newValue: clone(value) };
        }
        emitStorage(changes, area);
        if (typeof callback === "function") callback();
        return Promise.resolve();
      },
      remove(keys, callback) {
        if (typeof keys === "string") keys = [keys];
        const changes = {};
        for (const key of keys || []) {
          const storageKey = PREFIX + area + "." + key;
          const oldValue = readArea(area)[key];
          if (globalThis.SenseiStorage && typeof globalThis.SenseiStorage.remove === "function") globalThis.SenseiStorage.remove(area, key);\n          else localStorage.removeItem(storageKey);
          if (oldValue !== undefined) changes[key] = { oldValue: clone(oldValue) };
        }
        emitStorage(changes, area);
        if (typeof callback === "function") callback();
        return Promise.resolve();
      },
      clear(callback) {\n        if (globalThis.SenseiStorage && typeof globalThis.SenseiStorage.clear === "function") globalThis.SenseiStorage.clear(area);\n        else return this.remove(Object.keys(readArea(area)), callback);\n        if (typeof callback === "function") callback();\n        return Promise.resolve();\n      }
    };
  }

  function marketCacheKey(asset, period) {
    return "sensei.robot.market-cache." + encodeURIComponent(String(asset || "").trim()) + "." + Math.max(1, Math.floor(Number(period) || 60));
  }
  function normalizeMarketCandle(item) {
    if (!item || typeof item !== "object") return null;
    const time = Number(item.time), open = Number(item.open), high = Number(item.high);
    const low = Number(item.low), close = Number(item.close);
    if (![time, open, high, low, close].every(Number.isFinite) || time <= 0) return null;
    const candle = { time, open, high, low, close };
    const volume = Number(item.volume);
    if (Number.isFinite(volume)) candle.volume = volume;
    return candle;
  }
  function handleLocalMarketCache(message) {
    const payload = message?.payload || {};
    const type = String(message?.type || "");
    if (type === "PT_MARKET_CACHE_GET") {
      const period = Math.max(1, Math.floor(Number(payload.period) || 60));
      const assets = [...new Set((Array.isArray(payload.assets) ? payload.assets : [])
        .map(value => String(value || "").trim()).filter(Boolean))].slice(0, 250);
      const records = {};
      for (const asset of assets) {
        try {
          const record = JSON.parse(localStorage.getItem(marketCacheKey(asset, period)) || "null");
          if (record && Date.now() - Number(record.savedAt || 0) <= 7 * 24 * 60 * 60 * 1000) records[asset] = record;
        } catch (_) {}
      }
      return { ok: true, records, localOnly: true };
    }
    if (type === "PT_MARKET_CACHE_PUT") {
      const asset = String(payload.asset || "").trim();
      const period = Math.max(1, Math.floor(Number(payload.period) || 60));
      if (!asset || !Array.isArray(payload.historyItems)) return { ok: true, saved: false, reason: "invalid_payload", localOnly: true };
      const historyItems = payload.historyItems.slice(-240).map(normalizeMarketCandle).filter(Boolean);
      if (historyItems.length < 20) return { ok: true, saved: false, candles: historyItems.length, localOnly: true };
      const record = {
        key: asset + "|" + period, asset, period, savedAt: Date.now(),
        lastCandleTime: Number(historyItems[historyItems.length - 1].time), historyItems
      };
      try {
        localStorage.setItem(marketCacheKey(asset, period), JSON.stringify(record));
        return { ok: true, saved: true, candles: historyItems.length, localOnly: true };
      } catch (error) {
        return { ok: false, saved: false, error: "LOCAL_MARKET_CACHE_FULL", detail: String(error?.message || error) };
      }
    }
    if (type === "PT_MARKET_CACHE_CLEAR") {
      const keys = [];
      for (let i = 0; i < localStorage.length; i++) {
        const key = localStorage.key(i);
        if (key && key.startsWith("sensei.robot.market-cache.")) keys.push(key);
      }
      for (const key of keys) localStorage.removeItem(key);
      return { ok: true, cleared: true, localOnly: true };
    }
    return null;
  }

  function sendNative(message, callback) {
    const localResult = handleLocalMarketCache(message);
    if (localResult) {
      const localPromise = Promise.resolve(localResult);
      if (typeof callback === "function") localPromise.then(callback);
      return localPromise;
    }
    const id = "content-" + (++sequence);
    const promise = new Promise(resolve => {
      pending.set(id, resolve);
      try {
        if (!globalThis.SenseiContentNative || typeof globalThis.SenseiContentNative.postContentMessage !== "function") {
          pending.delete(id);
          resolve({ ok: false, error: "SENSEI_NATIVE_CONTENT_BRIDGE_MISSING" });
          return;
        }
        globalThis.SenseiContentNative.postContentMessage(JSON.stringify(message || {}), id);
      } catch (error) {
        pending.delete(id);
        resolve({ ok: false, error: String(error?.message || error) });
      }
      setTimeout(() => {
        const resolvePending = pending.get(id);
        if (!resolvePending) return;
        pending.delete(id);
        resolvePending({ ok: false, error: "SENSEI_NATIVE_MESSAGE_TIMEOUT" });
      }, 18000);
    });
    if (typeof callback === "function") promise.then(callback);
    return promise;
  }

  window.addEventListener("message", event => {
    if (event.source !== window) return;
    const data = event.data;
    if (!data || typeof data !== "object") return;
    if (data.__SENSEI_CONTENT_RUNTIME__ === "RESPONSE") {
      const resolve = pending.get(String(data.id));
      if (!resolve) return;
      pending.delete(String(data.id));
      resolve(data.response || { ok: false, error: "EMPTY_NATIVE_RESPONSE" });
      return;
    }
    if (data.__SENSEI_CONTENT_RUNTIME__ !== "DISPATCH") return;
    const message = data.message || {};
    const id = String(data.id || "");
    let answered = false;
    const sendResponse = response => {
      if (answered) return;
      answered = true;
      try {
        globalThis.SenseiContentNative?.postContentResponse(
          id, JSON.stringify(response == null ? { ok: true } : response)
        );
      } catch (_) {}
    };
    if (!messageListeners.size) {
      sendResponse({ ok: false, error: "CONTENT_CONTROLLER_NOT_READY" });
      return;
    }
    for (const listener of [...messageListeners]) {
      try {
        const result = listener(message, { id: "sensei-android", url: location.href }, sendResponse);
        if (result && typeof result.then === "function") result.then(value => {
          if (value !== undefined) sendResponse(value);
        }).catch(error => sendResponse({ ok: false, error: String(error?.message || error) }));
        else if (result !== true && result !== undefined && !answered) sendResponse(result);
      } catch (error) {
        sendResponse({ ok: false, error: String(error?.message || error) });
      }
    }
    if (!answered) setTimeout(() => sendResponse({ ok: false, error: "CONTENT_LISTENER_NO_RESPONSE" }), 16000);
  });

  const chromeApi = globalThis.chrome || (globalThis.chrome = {});
  const runtime = chromeApi.runtime || (chromeApi.runtime = {});
  runtime.id = "sensei-android-content";
  runtime.getManifest = () => ({ manifest_version: 3, version: "2.1.3-sensei-port" });
  runtime.getURL = path => new URL(String(path || ""), location.href).href;
  runtime.onMessage = runtime.onMessage || {
    addListener(fn) { if (typeof fn === "function") messageListeners.add(fn); },
    removeListener(fn) { messageListeners.delete(fn); },
    hasListener(fn) { return messageListeners.has(fn); }
  };
  runtime.sendMessage = (message, callback) => sendNative(message, callback);

  const storage = chromeApi.storage || (chromeApi.storage = {});
  storage.local = areaApi("local");
  storage.session = areaApi("session");
  storage.onChanged = {
    addListener(fn) { if (typeof fn === "function") storageListeners.add(fn); },
    removeListener(fn) { storageListeners.delete(fn); },
    hasListener(fn) { return storageListeners.has(fn); }
  };

  // Chrome storage.onChanged normally spans extension contexts. The Android port
  // has two WebViews, so poll the shared native store and emit equivalent local
  // change events when the dashboard edits settings in its own WebView.
  if (globalThis.SenseiStorage && typeof globalThis.SenseiStorage.getAll === "function") {
    let previousShared = { local: readArea("local"), session: readArea("session") };
    setInterval(() => {
      for (const area of ["local", "session"]) {
        const next = readArea(area);
        const previous = previousShared[area] || {};
        const changes = {};
        for (const key of new Set([...Object.keys(previous), ...Object.keys(next)])) {
          const before = previous[key], after = next[key];
          if (JSON.stringify(before) === JSON.stringify(after)) continue;
          changes[key] = {};
          if (before !== undefined) changes[key].oldValue = clone(before);
          if (after !== undefined) changes[key].newValue = clone(after);
        }
        if (Object.keys(changes).length) emitStorage(changes, area);
        previousShared[area] = next;
      }
    }, 1200);
  }

  console.info("[SENSEI] original content-controller runtime ready (shared native storage + message bridge)");
})();
