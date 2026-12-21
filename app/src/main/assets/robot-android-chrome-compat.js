/* SENSEI Android compatibility layer for the Pocket TRADE ROBOT dashboard.
 * Loaded before the original dashboard scripts inside Android WebView.
 * Implements only browser-extension APIs needed by the local dashboard.
 * Robot-owned licensing, remote-control and affiliate services are intentionally disabled.
 */
(() => {
  "use strict";
  if (window.__SENSEI_ROBOT_CHROME_COMPAT__) return;
  window.__SENSEI_ROBOT_CHROME_COMPAT__ = true;

  const PREFIX = "sensei.robot.storage.";
  const changeListeners = new Set();
  const clone = (value) => value == null ? value : JSON.parse(JSON.stringify(value));

  function readArea(area) {
    const out = {};
    for (let i = 0; i < localStorage.length; i++) {
      const key = localStorage.key(i);
      if (!key || !key.startsWith(PREFIX + area + ".")) continue;
      const name = key.slice((PREFIX + area + ".").length);
      try { out[name] = JSON.parse(localStorage.getItem(key)); } catch (_) {}
    }
    return out;
  }

  function normalizeKeys(keys, area) {
    const all = readArea(area);
    if (keys == null) return all;
    if (typeof keys === "string") keys = [keys];
    if (Array.isArray(keys)) return Object.fromEntries(keys.map(k => [k, all[k]]).filter(([,v]) => v !== undefined));
    if (typeof keys === "object") {
      const out = {};
      for (const [k, fallback] of Object.entries(keys)) out[k] = all[k] === undefined ? fallback : all[k];
      return out;
    }
    return {};
  }

  function storageArea(area) {
    return {
      get(keys, callback) {
        const result = normalizeKeys(keys, area);
        if (typeof callback === "function") callback(clone(result));
        return Promise.resolve(clone(result));
      },
      set(items, callback) {
        const changes = {};
        for (const [key, value] of Object.entries(items || {})) {
          const storageKey = PREFIX + area + "." + key;
          let oldValue;
          try { oldValue = JSON.parse(localStorage.getItem(storageKey)); } catch (_) {}
          localStorage.setItem(storageKey, JSON.stringify(value));
          changes[key] = { oldValue: clone(oldValue), newValue: clone(value) };
        }
        if (Object.keys(changes).length) {
          for (const listener of changeListeners) {
            try { listener(clone(changes), area); } catch (_) {}
          }
        }
        if (typeof callback === "function") callback();
        return Promise.resolve();
      },
      remove(keys, callback) {
        if (typeof keys === "string") keys = [keys];
        const changes = {};
        for (const key of keys || []) {
          const storageKey = PREFIX + area + "." + key;
          let oldValue;
          try { oldValue = JSON.parse(localStorage.getItem(storageKey)); } catch (_) {}
          localStorage.removeItem(storageKey);
          if (oldValue !== undefined) changes[key] = { oldValue: clone(oldValue) };
        }
        if (Object.keys(changes).length) {
          for (const listener of changeListeners) {
            try { listener(clone(changes), area); } catch (_) {}
          }
        }
        if (typeof callback === "function") callback();
        return Promise.resolve();
      },
      clear(callback) {
        const all = readArea(area);
        return this.remove(Object.keys(all), callback);
      }
    };
  }

  const commandMap = {
    PO_CONNECT: "CONNECT",
    PO_DISCONNECT: "DISCONNECT",
    PO_SUBSCRIBE: "SUBSCRIBE",
    PO_TRADE: "TRADE",
    PO_GET_STATE: "GET_STATE",
    PT_FORCE_TIMEFRAME_RESUBSCRIBE: "SUBSCRIBE",
    PT_TESTER_COLLECT_HISTORY: "HISTORY"
  };

  async function sendToPocket(message = {}) {
    const type = String(message.type || "");
    if (type === "PO_FIND_TAB") {
      return { ok: true, tab: { id: 1, title: "Pocket Option", url: location.href, status: "complete" } };
    }
    if (type === "PO_GET_LAST_STATE") {
      const stored = await chrome.storage.local.get(["poBridgeState", "poProfitStats"]);
      let live = null;
      try { live = await window.SenseiRobot?.command("GET_STATE"); } catch (_) {}
      const state = live?.state || stored.poBridgeState || null;
      if (state) await chrome.storage.local.set({ poBridgeState: state });
      return { ok: true, state, profitStats: stored.poProfitStats || null };
    }
    if (type === "PO_ENSURE_TAB_BRIDGE") return { ok: true, tabId: 1, bridge: true };
    if (type === "PO_RELOAD_TAB") { location.reload(); return { ok: true }; }
    if (type === "PO_FOCUS_TAB") return { ok: true, tabId: 1 };
    if (type === "PT_GET_RUNTIME_INFO") {
      return { ok: true, platform: "android-webview", app: "SENSEI", robotCompatibility: "partial" };
    }
    if (type.startsWith("PT_") && !commandMap[type]) {
      return { ok: false, disabled: true, error: "Эта серверная функция Pocket TRADE ROBOT не переносится в SENSEI." };
    }
    const command = commandMap[type];
    if (!command) return { ok: false, error: "UNSUPPORTED_ANDROID_MESSAGE:" + type };
    const payload = message.payload || message;
    try {
      const result = await window.SenseiRobot.command(command, payload);
      if (result?.state) await chrome.storage.local.set({ poBridgeState: result.state });
      return result;
    } catch (error) {
      return { ok: false, error: String(error?.message || error) };
    }
  }

  window.chrome = window.chrome || {};
  chrome.runtime = chrome.runtime || {};
  chrome.runtime.id = "sensei-android";
  chrome.runtime.getManifest = () => ({ version: "2.1.3-sensei-port", manifest_version: 3 });
  chrome.runtime.getURL = (path) => new URL(path, location.href).href;
  chrome.runtime.reload = () => location.reload();
  chrome.runtime.sendMessage = (message, callback) => {
    const promise = sendToPocket(message);
    if (typeof callback === "function") promise.then(callback).catch(() => callback({ ok: false }));
    return promise;
  };
  chrome.storage = chrome.storage || {};
  chrome.storage.local = storageArea("local");
  chrome.storage.session = storageArea("session");
  chrome.storage.onChanged = {
    addListener(listener) { if (typeof listener === "function") changeListeners.add(listener); },
    removeListener(listener) { changeListeners.delete(listener); }
  };
  chrome.tabs = chrome.tabs || {};
  chrome.tabs.sendMessage = (_tabId, message, callback) => {
    const promise = sendToPocket(message);
    if (typeof callback === "function") promise.then(callback).catch(() => callback({ ok: false }));
    return promise;
  };
  chrome.tabs.query = async () => [{ id: 1, title: "Pocket Option", url: location.href, status: "complete" }];
  chrome.tabs.get = async () => ({ id: 1, title: "Pocket Option", url: location.href, status: "complete" });
  chrome.tabs.update = async (_id, props = {}) => {
    if (props.url) location.href = props.url;
    return { id: 1, ...props };
  };
  chrome.tabs.reload = async () => location.reload();
  console.info("[SENSEI] Android Chrome API compatibility layer ready");
})();