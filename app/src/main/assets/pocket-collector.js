/*
 * SENSEI Pocket Option market collector.
 * Adapted with permission from the Pocket TRADE ROBOT 2.1.3 source architecture:
 * MAIN-world WebSocket interception, Socket.IO attachment assembly and the
 * single-lane fast-history scanner. SENSEI forwards market data only.
 *
 * Auth payloads are kept in page memory solely to authenticate the local
 * history socket. They are never posted to Android or to SENSEI servers.
 */
(() => {
  "use strict";
  const BUILD = "sensei-pocket-collector-1.0.0";
  if (window.__SENSEI_POCKET_COLLECTOR__ === BUILD) return;
  window.__SENSEI_POCKET_COLLECTOR__ = BUILD;

  const host = String(location.hostname || "").toLowerCase();
  if (!(host === "pocketoption.com" || host.endsWith(".pocketoption.com") ||
        host === "po.trade" || host.endsWith(".po.trade"))) return;

  const NativeWebSocket = window.WebSocket;
  if (typeof NativeWebSocket !== "function") return;
  const nativeSend = NativeWebSocket.prototype.send;
  const OTC = /^[A-Z]{6}_otc$/;
  const symbols = new Set();
  const socketMeta = new WeakMap();
  const seen = new Set();
  const pending = [];
  let activeAuth = null;
  let activeSocketUrl = null;
  let scanner = null;
  let scannerReady = false;
  let scannerAuthSent = false;
  let scannerIndex = 0;
  let scanTimer = 0;
  let flushTimer = 0;
  let scanPeriod = 60;
  let visibleAsset = null;
  let scannerAsset = null;
  let historyPending = false;
  let historyTimeout = 0;
  let lastStatus = "";
  let receivedLive = 0;
  let receivedHistory = 0;
  const MAX_BATCH = 120;

  function status(message) {
    if (message === lastStatus) return;
    lastStatus = message;
    try { window.SenseiNative?.postStatus(String(message).slice(0, 180)); } catch {}
  }

  function timestampMs(value) {
    const n = Number(value);
    if (!Number.isFinite(n) || n <= 0) return null;
    if (n > 1e17) return Math.floor(n / 1e6);
    if (n > 1e14) return Math.floor(n / 1e3);
    if (n > 1e11) return Math.floor(n);
    if (n > 946684800 && n < 4102444800) return Math.floor(n * 1000);
    return null;
  }

  function normalizeSymbol(value) {
    if (typeof value !== "string") return null;
    const s = value.trim().replace(/^#/, "").replace(/\s+/g, "").toUpperCase();
    return OTC.test(s) ? s : null;
  }

  function safeJson(value) {
    if (typeof value !== "string") return null;
    const s = value.trim();
    if (!(s.startsWith("{") || s.startsWith("["))) return null;
    try { return JSON.parse(s); } catch { return null; }
  }

  function decodeRaw(raw) {
    if (typeof raw === "string") return Promise.resolve(raw);
    if (raw instanceof ArrayBuffer) return Promise.resolve(new TextDecoder().decode(raw));
    if (ArrayBuffer.isView(raw)) {
      return Promise.resolve(new TextDecoder().decode(raw.buffer.slice(raw.byteOffset, raw.byteOffset + raw.byteLength)));
    }
    if (typeof Blob !== "undefined" && raw instanceof Blob) return raw.text();
    return Promise.resolve("");
  }

  function countPlaceholders(value, depth = 0) {
    if (depth > 10 || value == null || typeof value !== "object") return 0;
    if (Array.isArray(value)) return value.reduce((n, item) => n + countPlaceholders(item, depth + 1), 0);
    if (value._placeholder === true) return 1;
    return Object.values(value).reduce((n, item) => n + countPlaceholders(item, depth + 1), 0);
  }

  function replacePlaceholders(value, attachments, depth = 0) {
    if (depth > 10 || value == null || typeof value !== "object") return value;
    if (Array.isArray(value)) return value.map(item => replacePlaceholders(item, attachments, depth + 1));
    if (value._placeholder === true) {
      const i = Number(value.num);
      return Number.isInteger(i) && i >= 0 && i < attachments.length ? attachments[i] : value;
    }
    const out = {};
    for (const [key, item] of Object.entries(value)) out[key] = replacePlaceholders(item, attachments, depth + 1);
    return out;
  }

  function parseEventFrame(text) {
    if (typeof text !== "string") return null;
    const start = text.indexOf("[");
    if (start < 0) return null;
    try {
      const packet = JSON.parse(text.slice(start));
      if (!Array.isArray(packet) || typeof packet[0] !== "string") return null;
      const prefix = text.slice(0, start);
      const match = prefix.match(/^45(\d+)-/);
      return { event: packet[0], payload: packet[1], packet, attachments: match ? Number(match[1]) : countPlaceholders(packet) };
    } catch { return null; }
  }

  function addTick(symbolValue, timeValue, priceValue, source, fallback = null) {
    const symbol = normalizeSymbol(symbolValue) || fallback;
    const timestamp = timestampMs(timeValue);
    const price = Number(priceValue);
    if (!symbol || !timestamp || !Number.isFinite(price) || price <= 0) return;
    const now = Date.now();
    if (source === "pocket-option-live" && (timestamp > now + 5000 || now - timestamp > 60000)) return;
    if (source === "pocket-option-history" && (timestamp > now + 5000 || now - timestamp > 7 * 86400000)) return;
    const key = symbol + "|" + timestamp + "|" + price;
    if (seen.has(key)) return;
    seen.add(key);
    if (seen.size > 12000) {
      const keep = Array.from(seen).slice(-6000);
      seen.clear();
      keep.forEach(x => seen.add(x));
    }
    pending.push({ symbol, timestamp, price, volume: 0, source });
    if (source === "pocket-option-history") receivedHistory++;
    else receivedLive++;
    if (pending.length >= MAX_BATCH) flush();
    else if (!flushTimer) flushTimer = setTimeout(flush, 450);
  }

  function extractTicks(payload, source, fallback = null) {
    let count = 0;
    const walk = (value, depth = 0, contextSymbol = fallback) => {
      if (depth > 10 || value == null) return;
      const nested = safeJson(value);
      if (nested != null) { walk(nested, depth + 1, contextSymbol); return; }
      if (Array.isArray(value)) {
        if (value.length >= 3 && typeof value[0] === "string") {
          const symbol = normalizeSymbol(value[0]);
          if (symbol) { addTick(symbol, value[1], value[2], source); count++; }
        } else if (value.length === 2 && contextSymbol) {
          addTick(contextSymbol, value[0], value[1], source, contextSymbol); count++;
        }
        for (const item of value) walk(item, depth + 1, contextSymbol);
        return;
      }
      if (typeof value !== "object") return;
      const symbol = normalizeSymbol(value.asset ?? value.symbol ?? value.ticker) || contextSymbol;
      const time = value.time ?? value.timestamp ?? value.ts ?? value.createdAt ?? value.date;
      const isOhlc = value.open != null || value.high != null || value.low != null || value.o != null || value.h != null || value.l != null;
      const price = value.price ?? value.quote ?? value.rate ?? (!isOhlc ? (value.close ?? value.value) : null);
      if (symbol && time != null && price != null) { addTick(symbol, time, price, source, contextSymbol); count++; }
      for (const [key, item] of Object.entries(value)) {
        const keySymbol = normalizeSymbol(key) || symbol;
        walk(item, depth + 1, keySymbol);
      }
    };
    walk(payload);
    return count;
  }

  function discoverSymbols(payload, depth = 0) {
    if (depth > 12 || payload == null) return;
    const nested = safeJson(payload);
    if (nested != null) { discoverSymbols(nested, depth + 1); return; }
    if (typeof payload === "string") {
      const s = normalizeSymbol(payload);
      if (s) symbols.add(s);
      return;
    }
    if (Array.isArray(payload)) {
      for (const item of payload) discoverSymbols(item, depth + 1);
      return;
    }
    if (typeof payload === "object") {
      for (const [key, value] of Object.entries(payload)) {
        const keySymbol = normalizeSymbol(key);
        if (keySymbol) symbols.add(keySymbol);
        discoverSymbols(value, depth + 1);
      }
    }
    if (symbols.size > 250) {
      const otc = Array.from(symbols).filter(s => OTC.test(s)).slice(0, 250);
      symbols.clear();
      otc.forEach(s => symbols.add(s));
    }
  }

  function flush() {
    if (flushTimer) clearTimeout(flushTimer);
    flushTimer = 0;
    if (!pending.length) return;
    const batch = pending.splice(0, MAX_BATCH);
    try {
      const bridge = window.SenseiNative;
      if (bridge && typeof bridge.postTicks === "function") {
        bridge.postTicks(JSON.stringify(batch));
        status("Сбор активен · live " + receivedLive + " · history " + receivedHistory + " · OTC " + symbols.size);
      } else {
        status("Нет связи с приложением SENSEI");
      }
    } catch (error) {
      status("Ошибка передачи котировок: " + String(error?.message || error));
    }
    if (pending.length) flushTimer = setTimeout(flush, 50);
  }

  function captureAuth(payload, socket) {
    if (!payload || typeof payload !== "object") return;
    activeAuth = payload;
    activeSocketUrl = socket?.url || activeSocketUrl;
    if (scanner && scanner.readyState < 2) return;
    startScanner();
  }

  function sendScannerAuth() {
    if (!scanner || scanner.readyState !== 1 || !activeAuth || scannerAuthSent) return;
    const auth = { ...activeAuth, isFastHistory: true };
    scannerAuthSent = true;
    scanner.send('42["auth",' + JSON.stringify(auth) + "]");
  }

  function startScanner() {
    if (!activeSocketUrl || !activeAuth || scanner) return;
    try {
      scanner = new NativeWebSocket(activeSocketUrl);
      scannerReady = false;
      scannerAuthSent = false;
      scanner.addEventListener("message", event => { void handleScannerRaw(event.data); });
      scanner.addEventListener("close", () => {
        scanner = null;
        scannerReady = false;
        scannerAuthSent = false;
        if (scanTimer) clearTimeout(scanTimer);
        scanTimer = setTimeout(startScanner, 2500);
        status("Сканер истории переподключается");
      });
      scanner.addEventListener("error", () => status("Ошибка WebSocket сканера истории"));
    } catch (error) {
      scanner = null;
      status("Не удалось открыть сканер истории: " + String(error?.message || error));
    }
  }

  function scheduleScan(delay = 350) {
    if (scanTimer) clearTimeout(scanTimer);
    scanTimer = setTimeout(scanNext, delay);
  }

  function scanNext() {
    if (!scanner || scanner.readyState !== 1 || !scannerReady || !symbols.size) {
      scheduleScan(1200);
      return;
    }
    const list = Array.from(symbols);
    if (!list.length) return scheduleScan(1200);
    if (historyPending) { scheduleScan(180); return; }
    const asset = list[scannerIndex % list.length];
    scannerIndex = (scannerIndex + 1) % list.length;
    scannerAsset = asset;
    historyPending = true;
    try {
      scanner.send('42["changeSymbol",' + JSON.stringify({ asset, period: scanPeriod }) + "]");
      if (historyTimeout) clearTimeout(historyTimeout);
      historyTimeout = setTimeout(() => {
        historyPending = false;
        scheduleScan(100);
      }, 4200);
    } catch {
      historyPending = false;
      scheduleScan(500);
    }
  }

  async function handleScannerRaw(raw) {
    const text = await decodeRaw(raw);
    if (!text) return;
    if (raw !== text && scanner.__senseiPending) {
      let attachment;
      try { attachment = JSON.parse(text); } catch { attachment = text; }
      scanner.__senseiPending.parts.push(attachment);
      if (scanner.__senseiPending.parts.length >= scanner.__senseiPending.expected) {
        const packet = replacePlaceholders(scanner.__senseiPending.frame.packet, scanner.__senseiPending.parts);
        scanner.__senseiPending = null;
        handleMarketEvent(packet[0], packet[1], "pocket-option-history");
      }
      return;
    }
    if (text === "2") { try { nativeSend.call(scanner, "3"); } catch {} return; }
    if (text.startsWith("0") && !text.startsWith("40")) {
      try { nativeSend.call(scanner, "40"); } catch {}
      return;
    }
    if (text === "40" || text.startsWith("40{")) {
      sendScannerAuth();
      return;
    }
    const frame = parseEventFrame(text);
    if (!frame) return;
    if (frame.attachments > 0) {
      scanner.__senseiPending = { frame, parts: [], expected: frame.attachments };
      return;
    }
    handleMarketEvent(frame.event, frame.payload, "pocket-option-history");
  }

  async function handleRaw(socket, raw, direction) {
    const text = await decodeRaw(raw);
    if (!text) return;
    const meta = socketMeta.get(socket);
    if (!meta?.market) return;
    if (direction === "in" && raw !== text && meta?.pending) {
      let attachment;
      try { attachment = JSON.parse(text); } catch { attachment = text; }
      meta.pending.parts.push(attachment);
      if (meta.pending.parts.length >= meta.pending.expected) {
        const packet = replacePlaceholders(meta.pending.frame.packet, meta.pending.parts);
        const frame = { event: packet[0], payload: packet[1] };
        meta.pending = null;
        handleMarketEvent(frame.event, frame.payload, "pocket-option-live");
      }
      return;
    }
    const frame = parseEventFrame(text);
    if (!frame) return;
    if (direction === "out" && socket !== scanner && frame.event === "auth") {
      captureAuth(frame.payload, socket);
      status("Pocket Option отправил данные авторизации · жду подтверждение сервера");
      return;
    }
    if (direction === "out" && socket !== scanner && frame.event === "changeSymbol") {
      visibleAsset = normalizeSymbol(frame.payload?.asset) || visibleAsset;
      const period = Number(frame.payload?.period);
      if (Number.isFinite(period) && period > 0) scanPeriod = Math.min(900, Math.max(5, Math.floor(period)));
      return;
    }
    if (direction !== "in") return;
    if (frame.attachments > 0) {
      if (meta) meta.pending = { frame, parts: [], expected: frame.attachments };
      return;
    }
    handleMarketEvent(frame.event, frame.payload, "pocket-option-live");
  }

  function handleMarketEvent(event, payload, source) {
    if (event === "updateAssets" || event === "assets_list" || event === "updateAssetsV2") {
      discoverSymbols(payload);
      if (symbols.size) status("Каталог Pocket Option: " + symbols.size + " OTC-пар");
      if (scannerReady) scheduleScan(50);
      return;
    }
    if (event === "updateStream") {
      const fallback = source === "pocket-option-history" ? scannerAsset : visibleAsset;
      extractTicks(payload, source, fallback);
      return;
    }
    if (event === "updateHistoryNewFast" || event === "updateHistoryNew" ||
        event === "updateHistory" || event === "loadHistoryPeriod") {
      const tickSource = source === "pocket-option-history" ? "pocket-option-history" : "pocket-option-live";
      const fallback = source === "pocket-option-history" ? scannerAsset : visibleAsset;
      extractTicks(payload, tickSource, fallback);
      if (source === "pocket-option-history") {
        historyPending = false;
        if (historyTimeout) clearTimeout(historyTimeout);
        historyTimeout = 0;
        scheduleScan(180);
      }
      return;
    }
    if (event === "successauth" || event === "auth/success") {
      if (source === "pocket-option-history") {
        scannerReady = true;
        status("Авторизация сканера подтверждена · OTC-пар " + symbols.size);
        scheduleScan(100);
      } else {
        status("Pocket Option подтвердил авторизацию · подключаю рыночные данные");
        if (activeAuth && !scanner) startScanner();
      }
    }
  }

  function isMarketSocket(url) {
    try {
      const parsed = new URL(String(url || ""), location.href);
      const hostname = parsed.hostname.toLowerCase();
      return hostname === "po.market" || hostname.endsWith(".po.market");
    } catch { return false; }
  }

  function registerSocket(socket, url) {
    if (socketMeta.has(socket)) return;
    socketMeta.set(socket, { url: String(url || ""), market: isMarketSocket(url), pending: null });
    if (isMarketSocket(url)) {
      socket.addEventListener("open", () => status("WebSocket Pocket Option подключён · ожидаю авторизацию"));
      socket.addEventListener("close", () => status("WebSocket Pocket Option закрыт · ожидаю переподключение"));
      socket.addEventListener("error", () => status("Ошибка WebSocket Pocket Option"));
    }
    socket.addEventListener("message", event => { void handleRaw(socket, event.data, "in"); });
  }

  function WrappedWebSocket(...args) {
    const target = new.target || NativeWebSocket;
    const socket = Reflect.construct(NativeWebSocket, args, target === WrappedWebSocket ? NativeWebSocket : target);
    registerSocket(socket, args[0]);
    return socket;
  }
  Object.setPrototypeOf(WrappedWebSocket, NativeWebSocket);
  WrappedWebSocket.prototype = NativeWebSocket.prototype;
  for (const key of ["CONNECTING", "OPEN", "CLOSING", "CLOSED"]) {
    try { Object.defineProperty(WrappedWebSocket, key, { value: NativeWebSocket[key] }); } catch {}
  }
  NativeWebSocket.prototype.send = function(data) {
    if (this !== scanner && !socketMeta.has(this)) registerSocket(this, this.url || "");
    if (this !== scanner) void handleRaw(this, data, "out");
    return nativeSend.call(this, data);
  };
  window.WebSocket = WrappedWebSocket;

  window.addEventListener("beforeunload", () => {
    if (scanTimer) clearTimeout(scanTimer);
    if (flushTimer) clearTimeout(flushTimer);
    try { scanner?.close(1000, "SENSEI page unload"); } catch {}
  }, { once: true });

  status("SENSEI collector установлен · ожидаю авторизацию Pocket Option");
})();