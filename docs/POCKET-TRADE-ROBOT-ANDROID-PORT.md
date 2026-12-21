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
- `robot-android-chrome-compat.js` now emulates the dashboard's local/session storage API, storage change events, runtime metadata, tab messaging and a local-only strategy CRUD path. User strategies are saved as local drafts and are never falsely marked as server-saved.
- `PT_STRATEGY_TESTER_CONFIG` returns the locally saved strategy list. The actual portfolio tester remains unavailable until its engine is ported; the compatibility layer does not fabricate backtest results.
- Robot licensing, affiliate, remote-control and old server functions are deliberately disabled rather than redirected to the old vendor.

## Current integration status

The dashboard compatibility runtime is implemented as an asset but is not yet wired to a dashboard WebView. The original dashboard assets and original `page-bridge.js` still need to be bundled in the APK. The current APK therefore still uses the fallback collector. Do not treat this stage as a completed dashboard port.

The original page bridge handles `GET_STATE/PING`, `CONNECT`, `DISCONNECT`, `TRADE`, `SUBSCRIBE`, `CACHE_MODE`, `HISTORY` and `CLEAR_LOG`. A separate Android dashboard host is still required to route these commands between the local dashboard WebView and the Pocket Option WebView. Strategy tester, diagnostics, profit/trade ledger, and Android lifecycle messages also require native implementations before the original dashboard can run end-to-end.

## Build verification (2026-12-21)

- Android version 0.4.2 compiles successfully and the unit-test workflow completed successfully (run 50807165291).
- The build artifact is a verified APK archive, but it is still an integration-host build: it does not yet contain the original dashboard/strategy source files.
- The first host compile attempt failed on a Kotlin Regex replacement lambda; this was corrected by using the matched range and the subsequent CI run passed.
- Do not distribute 0.4.2 as the completed Robot port. It is an intermediate host/runtime build only.
