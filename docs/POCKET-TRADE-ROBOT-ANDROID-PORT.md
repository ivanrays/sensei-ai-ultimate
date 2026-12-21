# SENSEI Android port of Pocket TRADE ROBOT

## Source inventory (provided archive, v2.1.3)

The supplied project is a Manifest V3 Chrome extension, not a native Android Studio project. The Android port therefore keeps the original browser-side product and adds an Android host/runtime adapter.

### Files to port with their original responsibilities

- `dashboard.html`, `dashboard.css`, `holiday.css`, `dashboard.js`, `i18n.js`, `i18n-bundled.js`, `holiday.js`: original dashboard, styles, navigation, settings, strategy builder, tester, statistics and translations.
- `page-bridge.js`: MAIN-world Pocket Option WebSocket bridge, account state, asset catalogue, market stream, candle history and broker command transport.
- `content.js`, `content.css`: local strategy evaluation, signal dispatcher, chart-page UI and signal subscriptions.
- `background.js`: extension service-worker responsibilities; these must be split between Android lifecycle/host code and a small JS runtime adapter.
- `server-client.js`, `pocket-partners-client.js`: proprietary Robot server integrations. Do not carry their Robot licensing, remote-control, referral or server-authentication calls into SENSEI.

## Verified dashboard runtime contract

The HTML itself has no direct `chrome.*` calls, but `dashboard.js` uses:
- `chrome.runtime.sendMessage`, `getManifest`, `id`, `reload`
- `chrome.storage.local.get/set/remove`, `storage.session.get/set`, `storage.onChanged`
- `chrome.tabs.sendMessage`

The dashboard sends these principal message families:
- Pocket bridge: `PO_FIND_TAB`, `PO_GET_STATE`, `PO_GET_LAST_STATE`, `PO_CONNECT`, `PO_DISCONNECT`, `PO_SUBSCRIBE`, `PO_TRADE`, `PO_RELOAD_TAB`
- Strategies/tester: `PT_SAVE_CUSTOM_STRATEGY`, `PT_DELETE_CUSTOM_STRATEGY`, `PT_STRATEGY_TESTER_CONFIG`, `PT_STRATEGY_TESTER_RUN`, `PT_TESTER_COLLECT_HISTORY`
- Diagnostics: `PT_GET_SIGNAL_DIAGNOSTICS`, `PT_GET_LIVE_BROKER_STATS`, `PT_GET_TRADE_LEDGER`
- Robot-only services to replace/disable: `PT_SERVER_SYNC`, `PT_GET_SERVER_STATE`, affiliate, remote-control, trial, access-tier and Robot ticket endpoints.

## Android port sequence

1. Bundle the unmodified original dashboard and its local dependencies under `app/src/main/assets/robot-dashboard/`; apply SENSEI branding and load `robot-dashboard-mobile.css` after the original styles.
2. Add a WebView host for the dashboard and a Chrome-extension compatibility layer for local storage and message routing.
3. Inject the original `page-bridge.js` in the page MAIN world at document start; bridge its state/events to Kotlin without exporting Pocket Option credentials or session tokens.
4. Port only local strategy and signal logic from `content.js`; map its messages to the Android host and SENSEI market worker.
5. Port the necessary service-worker handlers from `background.js`; replace Robot-owned server APIs with SENSEI services or local implementations.
6. Port the original trade executor only after the account mode, payout, expiry, order deduplication and one-time execution authorization checks have a SENSEI-owned implementation. Verify on DEMO before considering live execution.

## Safety and correctness gates

- No Robot server endpoints, API keys, auth tokens, or licensing checks are to be copied into SENSEI.
- Pocket Option login/session material stays in the app/page context; only normalized market data and explicitly required non-sensitive state may reach SENSEI services.
- Chart timeframe and trade expiry remain independent settings.
- A connected WebSocket is not proof of fresh market data. Mark the feed LIVE only after recent upstream ticks with valid symbol, timestamp and price are observed.
- No automatic trade execution is considered ready until DEMO order open/close reconciliation passes.


## Port work added

- `robot-page-bridge-adapter.js` translates the original page bridge's `PAGE_STATE` and `PAGE_MARKET_DATA` events into the Android JavaScript interface and exposes `SenseiRobot.command()`.
- `SenseiCollectorBridge.kt` accepts normalized market ticks and public connection state only. It does not accept Pocket Option cookies, auth payloads or session tokens.
- `robot-android-chrome-compat.js` is the first Android-side compatibility layer for the dashboard's extension APIs: local/session storage, storage change listeners, runtime messaging and tab messaging. It routes the supported Pocket commands to `SenseiRobot.command()` and deliberately disables Robot-owned server/licensing functions.
- The compatibility layer is not yet active in the APK because the original dashboard assets and the original `page-bridge.js` have not yet been bundled. The current APK still uses the fallback collector. Do not treat this stage as a completed dashboard port.

## Message contract notes from source inspection

The original page bridge handles `GET_STATE/PING`, `CONNECT`, `DISCONNECT`, `TRADE`, `SUBSCRIBE`, `CACHE_MODE`, `HISTORY` and `CLEAR_LOG`. The Android compatibility runtime currently routes only the safe dashboard subset and history/timeframe requests. Strategy CRUD, strategy tester, diagnostics, profit/trade ledger, and Android lifecycle messages still require native implementations before the original dashboard can run end-to-end.
