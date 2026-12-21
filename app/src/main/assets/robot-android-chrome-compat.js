/* SENSEI Android compatibility runtime for the Pocket TRADE ROBOT dashboard.
 * Local-only replacements for the Chrome extension APIs used by dashboard.js.
 * No Robot licensing, affiliate, remote-control, or legacy server calls are made.
 */
(() => {
  "use strict";
  if (window.__SENSEI_ROBOT_CHROME_COMPAT__) return;
  window.__SENSEI_ROBOT_CHROME_COMPAT__ = true;

  const PREFIX = "sensei.robot.storage.";
  const storageListeners = new Set();
  const messageListeners = new Set();
  const clone = value => value == null ? value : JSON.parse(JSON.stringify(value));
  const readArea = area => {
    try {
      if (window.SenseiStorage && typeof window.SenseiStorage.getAll === "function") {
        return JSON.parse(window.SenseiStorage.getAll(area) || "{}");
      }
    } catch (error) { console.warn("[SENSEI] native storage read failed", error); }
    const out = {};
    for (let i = 0; i < localStorage.length; i++) {
      const key = localStorage.key(i);
      if (!key || !key.startsWith(PREFIX + area + ".")) continue;
      try { out[key.slice((PREFIX + area + ".").length)] = JSON.parse(localStorage.getItem(key)); } catch (_) {}
    }
    return out;
  };
  const emitStorage = (changes, area) => {
    if (!Object.keys(changes).length) return;
    for (const fn of storageListeners) { try { fn(clone(changes), area); } catch (e) { console.warn("[SENSEI] storage listener", e); } }
  };
  function storageArea(area) {
    return {
      get(keys, callback) {
        const all = readArea(area);
        let result;
        if (keys == null) result = all;
        else if (typeof keys === "string") result = keys in all ? { [keys]: all[keys] } : {};
        else if (Array.isArray(keys)) result = Object.fromEntries(keys.filter(k => k in all).map(k => [k, all[k]]));
        else if (typeof keys === "object") result = Object.fromEntries(Object.entries(keys).map(([k, fallback]) => [k, k in all ? all[k] : fallback]));
        else result = {};
        if (typeof callback === "function") callback(clone(result));
        return Promise.resolve(clone(result));
      },
      set(items, callback) {
        const changes = {};
        for (const [key, value] of Object.entries(items || {})) {
          const storageKey = PREFIX + area + "." + key;
          const oldValue = readArea(area)[key];
          if (window.SenseiStorage && typeof window.SenseiStorage.put === "function") window.SenseiStorage.put(area, key, JSON.stringify(value));
          else localStorage.setItem(storageKey, JSON.stringify(value));
          try { window.SenseiDashboardNative?.syncStorage(area, key, JSON.stringify(value), false); } catch (_) {}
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
          if (window.SenseiStorage && typeof window.SenseiStorage.remove === "function") window.SenseiStorage.remove(area, key);
          else localStorage.removeItem(storageKey);
          try { window.SenseiDashboardNative?.syncStorage(area, key, "null", true); } catch (_) {}
          if (oldValue !== undefined) changes[key] = { oldValue: clone(oldValue) };
        }
        emitStorage(changes, area);
        if (typeof callback === "function") callback();
        return Promise.resolve();
      },
      clear(callback) {
        if (window.SenseiStorage && typeof window.SenseiStorage.clear === "function") window.SenseiStorage.clear(area);
        else return this.remove(Object.keys(readArea(area)), callback);
        try { window.SenseiDashboardNative?.syncStorage(area, "__CLEAR__", "null", true); } catch (_) {}
        if (typeof callback === "function") callback();
        return Promise.resolve();
      }
    };
  }

  const commandMap = {
    PO_CONNECT: "CONNECT", PO_DISCONNECT: "DISCONNECT", PO_SUBSCRIBE: "SUBSCRIBE",
    PO_TRADE: "TRADE", PO_GET_STATE: "GET_STATE", PT_FORCE_TIMEFRAME_RESUBSCRIBE: "SUBSCRIBE",
    PT_TESTER_COLLECT_HISTORY: "PT_TESTER_COLLECT_HISTORY",
    PO_GET_LIVE_BROKER_STATS: "PO_GET_LIVE_BROKER_STATS",
    PO_GET_DIAGNOSTICS: "PO_GET_DIAGNOSTICS",
    PO_CLEAR_LOG: "PO_CLEAR_LOG"
  };
  const localServerState = () => ({
    platform: "SENSEI_ANDROID",
    access: { tier: "FREE", premium: false, authenticated: false, autoTrading: false, localOnly: true },
    entitlement: {
      tier: "FREE", premium: false, maxAssets: 3,
      features: { strategyBuilder: true, strategyTester: false, autoTrading: false }
    },
    strategies: [],
    localOnly: true
  });
  async function getSettings() {
    const data = await chrome.storage.local.get("poBridgeSettings");
    return data.poBridgeSettings && typeof data.poBridgeSettings === "object" ? data.poBridgeSettings : {};
  }
  async function saveSettings(patch) {
    const current = await getSettings();
    const next = { ...current, ...patch };
    await chrome.storage.local.set({ poBridgeSettings: next });
    return next;
  }
  async function sendToPocket(message = {}) {
    const type = String(message.type || "");
    if (type === "PO_FIND_TAB") return { ok: true, tab: { id: 1, title: "Pocket Option", url: location.href, status: "complete" } };
    if (type === "PO_GET_LAST_STATE" || type === "PO_GET_STATE") {
      let live = null;
      try { live = await window.SenseiRobot?.command("GET_STATE"); } catch (_) {}
      const stored = await chrome.storage.local.get(["poBridgeState", "poProfitStats"]);
      const state = live?.state || stored.poBridgeState || null;
      if (state) await chrome.storage.local.set({ poBridgeState: state });
      return { ok: true, state, profitStats: stored.poProfitStats || null };
    }
    if (type === "PO_GET_DIAGNOSTICS" || type === "PO_GET_LIVE_BROKER_STATS" || type === "PO_CLEAR_LOG") {
      try { return await window.SenseiRobot.command(type); }
      catch (error) { return { ok: false, error: String(error?.message || error) }; }
    }
    if (type === "PO_GET_PROFIT_STATS") {
      const stored = await chrome.storage.local.get(["poBridgeState", "poProfitStats"]);
      return { ok: true, profitStats: stored.poProfitStats || stored.poBridgeState?.trades?.statistics || null, localOnly: true };
    }
    if (type === "PO_RESET_PROFIT_STATS") {
      await chrome.storage.local.remove("poProfitStats");
      return { ok: true, profitStats: null, localOnly: true };
    }
    if (type === "PT_GET_TRADE_LEDGER") {
      const stored = await chrome.storage.local.get("senseiTradeLedger");
      return { ok: true, ledger: Array.isArray(stored.senseiTradeLedger) ? stored.senseiTradeLedger : [], localOnly: true };
    }
    if (type === "PO_RESET_TRADE_LEDGER") {
      await chrome.storage.local.set({ senseiTradeLedger: [] });
      return { ok: true, ledger: [], localOnly: true };
    }
    if (type === "PO_CLEAR_LOG") {
      try { return await window.SenseiRobot.command("PO_CLEAR_LOG"); }
      catch (error) { return { ok: false, error: String(error?.message || error) }; }
    }
    if (type === "PO_ENSURE_TAB_BRIDGE") return { ok: true, tabId: 1, bridge: Boolean(window.SenseiRobot) };
    if (type === "PO_RELOAD_TAB") { location.reload(); return { ok: true }; }
    if (type === "PO_FOCUS_TAB") return { ok: true, tabId: 1 };
    if (type === "PT_GET_RUNTIME_INFO") return { ok: true, platform: "android-webview", app: "SENSEI", robotCompatibility: "local-port" };
    if (type === "PT_GET_SERVER_STATE" || type === "PT_SERVER_SYNC" || type === "PO_GET_ACCESS_STATE") {
      const state = localServerState();
      await chrome.storage.local.set({ ptServerState: state });
      return { ok: true, serverState: state, state, entitlement: state.entitlement, access: state.access, limits: { maxAssets: 3, autoTrading: false }, strategies: [] };
    }
    if (type === "PT_SAVE_CUSTOM_STRATEGY") {
      const payload = message.payload || {};
      const config = payload.config && typeof payload.config === "object" ? payload.config : {};
      const id = String(payload.id || config.id || ("custom-sensei-" + Date.now().toString(36) + Math.random().toString(36).slice(2, 7)));
      const name = String(payload.name || config.name || "Моя стратегия").trim().slice(0, 80);
      const item = { ...config, id, name, title: name, description: String(payload.description || config.description || ""), config: { ...config, name }, serverSaved: false, localOnly: true };
      const settings = await getSettings();
      const list = Array.isArray(settings.builderStrategies) ? settings.builderStrategies : [];
      const next = [...list.filter(x => String(x?.id) !== id), item];
      await saveSettings({ builderStrategies: next, activeStrategyId: id });
      return { ok: true, strategy: item, duplicate: false, localOnly: true, serverState: localServerState() };
    }
    if (type === "PT_DELETE_CUSTOM_STRATEGY") {
      const id = String(message.strategyId || message.payload?.strategyId || "");
      const settings = await getSettings();
      const list = Array.isArray(settings.builderStrategies) ? settings.builderStrategies : [];
      const next = list.filter(x => String(x?.id) !== id);
      await saveSettings({ builderStrategies: next, activeStrategyId: settings.activeStrategyId === id ? "" : settings.activeStrategyId });
      return { ok: true, alreadyMissing: next.length === list.length, localOnly: true, serverState: localServerState() };
    }
    if (type === "PT_STRATEGY_TESTER_CONFIG") {
      const settings = await getSettings();
      return { ok: true, strategies: Array.isArray(settings.builderStrategies) ? settings.builderStrategies : [], entitlement: localServerState().entitlement, localOnly: true };
    }
    if (type === "PT_GET_LEGAL_CONSENT") {
      const stored = await chrome.storage.local.get("senseiLegalConsent");
      return { ok: true, consent: stored.senseiLegalConsent || null, localOnly: true };
    }
    if (type === "PT_ACCEPT_LEGAL_CONSENT") {
      const consent = { accepted: true, acceptedAt: Date.now(), version: "sensei-local-1" };
      await chrome.storage.local.set({ senseiLegalConsent: consent });
      return { ok: true, consent, localOnly: true };
    }
    if (type === "PT_GET_SIGNAL_DIAGNOSTICS") {
      const stored = await chrome.storage.local.get(["ptSignalDiagnostics", "poBridgeState"]);
      return { ok: true, diagnostics: stored.ptSignalDiagnostics || { platform: "SENSEI_ANDROID", state: stored.poBridgeState || null, localOnly: true } };
    }
    if (type.startsWith("PT_") && !commandMap[type]) {
      return { ok: false, disabled: true, error: "Функция ещё не перенесена в SENSEI и не обращается к серверам Pocket TRADE ROBOT." };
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
  const runtime = chrome.runtime = chrome.runtime || {};
  runtime.id = "sensei-android";
  runtime.getManifest = () => ({ version: "2.1.3-sensei-port", manifest_version: 3 });
  runtime.getURL = path => new URL(path, location.href).href;
  runtime.reload = () => location.reload();
  runtime.onMessage = runtime.onMessage || {
    addListener(fn) { if (typeof fn === "function") messageListeners.add(fn); },
    removeListener(fn) { messageListeners.delete(fn); },
    hasListener(fn) { return messageListeners.has(fn); }
  };
  runtime.sendMessage = (message, callback) => {
    const promise = sendToPocket(message);
    if (typeof callback === "function") promise.then(callback).catch(() => callback({ ok: false }));
    return promise;
  };
  const storage = chrome.storage = chrome.storage || {};
  storage.local = storageArea("local");
  storage.session = storageArea("session");
  storage.onChanged = {
    addListener(fn) { if (typeof fn === "function") storageListeners.add(fn); },
    removeListener(fn) { storageListeners.delete(fn); },
    hasListener(fn) { return storageListeners.has(fn); }
  };
  const tabs = chrome.tabs = chrome.tabs || {};
  tabs.sendMessage = (_tabId, message, callback) => {
    const promise = sendToPocket(message);
    if (typeof callback === "function") promise.then(callback).catch(() => callback({ ok: false }));
    return promise;
  };
  tabs.query = async () => [{ id: 1, title: "Pocket Option", url: location.href, status: "complete" }];
  tabs.get = async () => ({ id: 1, title: "Pocket Option", url: location.href, status: "complete" });
  tabs.update = async (_id, props = {}) => { if (props.url) location.href = props.url; return { id: 1, ...props }; };
  tabs.reload = async () => location.reload();

  // Local dashboard -> native bridge -> Pocket Option WebView.
  const nativePending = new Map();
  let nativeSequence = 0;
  window.__SENSEI_DASHBOARD_RESULT__ = (requestId, resultJson) => {
    const resolve = nativePending.get(String(requestId));
    if (!resolve) return;
    nativePending.delete(String(requestId));
    try { resolve(JSON.parse(resultJson)); }
    catch (_) { resolve({ ok: false, error: "INVALID_NATIVE_RESULT" }); }
  };
  const contentCommandTypes = {
    CONNECT: "PO_CONNECT", DISCONNECT: "PO_DISCONNECT", SUBSCRIBE: "PO_SUBSCRIBE",
    TRADE: "PO_TRADE", GET_STATE: "PO_GET_STATE", HISTORY: "PO_HISTORY"
  };
  window.SenseiRobot = Object.freeze({
    command(command, payload = {}) {
      return new Promise((resolve) => {
        const requestId = "dashboard-" + (++nativeSequence);
        nativePending.set(requestId, resolve);
        try {
          if (!window.SenseiDashboardNative || typeof window.SenseiDashboardNative.commandContent !== "function") {
            nativePending.delete(requestId);
            resolve({ ok: false, error: "NATIVE_DASHBOARD_BRIDGE_NOT_ATTACHED" });
            return;
          }
          const type = contentCommandTypes[String(command)] || String(command);
          window.SenseiDashboardNative.commandContent(
            JSON.stringify({ type, payload: payload || {} }), requestId
          );
        } catch (error) {
          nativePending.delete(requestId);
          resolve({ ok: false, error: String(error?.message || error) });
        }
      });
    }
  });
  console.info("[SENSEI] Android Chrome API compatibility runtime ready");
})();