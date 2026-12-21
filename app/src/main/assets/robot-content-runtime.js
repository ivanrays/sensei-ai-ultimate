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
          let oldValue;
          try { oldValue = JSON.parse(localStorage.getItem(storageKey)); } catch (_) {}
          localStorage.setItem(storageKey, JSON.stringify(value));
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
          let oldValue;
          try { oldValue = JSON.parse(localStorage.getItem(storageKey)); } catch (_) {}
          localStorage.removeItem(storageKey);
          if (oldValue !== undefined) changes[key] = { oldValue: clone(oldValue) };
        }
        emitStorage(changes, area);
        if (typeof callback === "function") callback();
        return Promise.resolve();
      },
      clear(callback) { return this.remove(Object.keys(readArea(area)), callback); }
    };
  }

  function sendNative(message, callback) {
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

  console.info("[SENSEI] original content-controller runtime ready (local storage + native bridge)");
})();
