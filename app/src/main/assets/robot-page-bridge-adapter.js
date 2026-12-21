(() => {
  "use strict";
  if (window.__SENSEI_ROBOT_PAGE_ADAPTER__) return;
  window.__SENSEI_ROBOT_PAGE_ADAPTER__ = true;

  const MARKER = "__PO_ACCOUNT_BRIDGE__";
  const pending = new Map();
  let sequence = 0;

  window.addEventListener("message", (event) => {
    if (event.source !== window) return;
    const data = event.data;
    if (!data || typeof data !== "object" || !data[MARKER]) return;

    if (data[MARKER] === "PAGE_STATE" || data[MARKER] === "PAGE_MARKET_DATA") {
      try {
        window.SenseiNative?.postRobotEvent(JSON.stringify({
          type: data[MARKER],
          state: data.state || null,
          snapshot: data.snapshot || null,
          asset: data.asset || null,
          period: data.period || null
        }));
      } catch (_) {}
      return;
    }

    if (data[MARKER] === "PAGE_RESPONSE" && data.id != null) {
      const waiter = pending.get(String(data.id));
      if (!waiter) return;
      pending.delete(String(data.id));
      clearTimeout(waiter.timer);
      if (data.ok) waiter.resolve(data.result);
      else waiter.reject(new Error(String(data.error || "Robot page bridge error")));
    }
  });

  window.SenseiRobot = Object.freeze({
    command(command, payload = {}) {
      const id = "sensei-" + (++sequence) + "-" + Date.now();
      return new Promise((resolve, reject) => {
        const timer = setTimeout(() => {
          pending.delete(id);
          reject(new Error("PAGE_BRIDGE_TIMEOUT:" + command));
        }, 15000);
        pending.set(id, { resolve, reject, timer });
        window.postMessage({
          [MARKER]: "EXTENSION_COMMAND",
          id,
          command: String(command),
          payload: payload && typeof payload === "object" ? payload : {}
        }, "*");
      });
    }
  });
})();