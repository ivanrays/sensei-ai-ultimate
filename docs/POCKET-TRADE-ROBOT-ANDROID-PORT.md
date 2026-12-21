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

## Source audit details (archive re-inspected)

The original archive manifest is MV3, version 2.1.3. It declares two content-script worlds on Pocket Option origins:

- MAIN world at `document_start`: `page-bridge.js` (241,765 bytes), which owns the broker WebSocket/page protocol.
- ISOLATED world at `document_start`: `content.js` (516,718 bytes) plus `content.css` (2,702 bytes), which owns strategy evaluation, signal dispatch, in-page UI and trade orchestration.
- Background service worker: `background.js` (304,105 bytes), which owns extension message routing, alarms, notifications, tab lifecycle, market cache and server-facing features.
- Dashboard resources: `dashboard.html` (123,655 bytes), `dashboard.css` (230,985 bytes), `dashboard.js` (474,549 bytes), `i18n.js` (183,006 bytes), `i18n-bundled.js` (494,788 bytes), `holiday.js` (5,577 bytes), `holiday.css` (217,895 bytes).
- Additional extension modules: `server-client.js` (79,100 bytes), `pocket-partners-client.js` (62,117 bytes), icons and VPN notice assets.

### Strategy engine functions identified in content.js

The original local strategy engine includes (among others):

- Profile/configuration: `normalizeStoredStrategyProfiles`, `strategyAnalysisPeriod`, `selectedStrategyPeriodMap`, `strategyCandleOffsetForAuto`, `strategyCompatibleWithGlobalExecution`.
- Signal pipeline: `runSignalDispatcher`, `enqueueServerSignal`, `processServerSignal`, `signalDeadlineMs`, `signalExpired`, `resetSignalExecutionPipeline`.
- Local candle analysis: `normalizeSnapshotCandle`, `customStrategyRequiredTargetPeriods`, `selectedStrategyCandleRequirements`, `emaSeriesForCandles`, `evaluateThreeCandleEmaSignal`, `evaluateLocalThreeCandleStrategies`.
- Auto engine and trade lifecycle: `runAutoEngine`, `tradePlanForAuto`, `tryReserveAutoTradeSlot`, `reconcileActiveAutoTrades`, `executeTradeCommand`.
- Calibration and learning: `normalizeStrategyCalibration`, `learnStrategyCalibrationFromDeal`, `updateStrategyCalibrationFromState`, `applyStrategyCalibration`.
- Tester history: `collectStrategyTesterHistory`.

These functions are coupled to shared state and messages in the same content script; copying only the named evaluator functions would not constitute a complete strategy port.

### Critical runtime finding

The current Android host has two WebViews and a native command router, but the original extension's three execution contexts are not yet fully reproduced. In particular, the original `content.js` isolated-world strategy engine and the `background.js` service-worker message handlers still need an Android-compatible host/runtime. The current Chrome compatibility asset is only a partial shim and must not be described as a complete MV3 runtime.

### Exact message contract extracted from the source

The dashboard emits these broker commands: `PO_CONNECT`, `PO_DISCONNECT`, `PO_ENSURE_TAB_BRIDGE`, `PO_FIND_TAB`, `PO_GET_ACCESS_STATE`, `PO_GET_LAST_STATE`, `PO_GET_LIVE_BROKER_STATS`, `PO_GET_PROFIT_STATS`, `PO_GET_STATE`, `PO_GET_TRADE_LEDGER`, `PO_RELOAD_TAB`, `PO_RESET_PROFIT_STATS`, `PO_RESET_TRADE_LEDGER`, `PO_SUBSCRIBE`, and `PO_TRADE`.

The content controller's own message listener handles `PO_CLEAR_LOG`, `PO_CONNECT`, `PO_DISCONNECT`, `PO_GET_DIAGNOSTICS`, `PO_GET_LIVE_BROKER_STATS`, `PO_GET_STATE`, `PO_HISTORY`, `PO_SUBSCRIBE`, `PO_TRADE`, `PT_ACCESS_NOTIFICATION`, `PT_CLOSE_IN_PAGE_DASHBOARD`, `PT_CONTENT_CAPABILITIES`, `PT_ENGINE_STATUS`, `PT_FORCE_TIMEFRAME_RESUBSCRIBE`, `PT_OPEN_IN_PAGE_DASHBOARD`, `PT_SERVER_BROADCAST`, `PT_SERVER_SIGNAL`, `PT_SHOW_STATUS_BAR`, `PT_SIGNAL_SOCKET_STATUS`, and `PT_TESTER_COLLECT_HISTORY`.

The background worker additionally routes local market-cache operations (`PT_MARKET_CACHE_GET/PUT/CLEAR`, `PT_MARKET_SNAPSHOT`, `PT_CACHE_BRIDGE_STATUS/HEALTH/CANDLES`), trade-access and ledger operations, strategy persistence, tester operations, server-signal subscription, and the original licensing/affiliate/remote-control operations. The latter must remain disabled in SENSEI rather than being silently redirected to the original vendor's endpoints.

### Android implementation order (dependency-correct)

1. Bundle the original dashboard files and preserve their relative paths so the original CSS, translations, icons, and scripts resolve unchanged; apply only a mobile layout/rebrand overlay.
2. Port the content controller into a dedicated isolated WebView execution context. It cannot safely be merged into the MAIN-world page bridge because that would expose extension-only state to the broker page.
3. Implement a typed Android message router for the content controller's message families and a persistent local store for strategies, settings, tester history, and trade ledger.
4. Port only the background-worker functions required by those local message families. Keep vendor licensing, affiliate, remote-control and account endpoints explicitly disabled.
5. Connect normalized market snapshots from the MAIN-world bridge to the isolated strategy engine; never pass raw auth payloads, cookies, or session tokens to the dashboard or SENSEI Worker.
6. Enable order execution only after the SENSEI-owned order gate and full DEMO reconciliation tests pass.

This order prevents a misleading UI-only port: the dashboard must not report a strategy, tester, or auto-trade feature as active until its actual engine and message path are present.

## Android content-runtime implementation (0.4.3 work)

Implemented in the Android host:

- `robot-content-runtime.js`: isolated-world Chrome API compatibility for the original content controller, including Promise/callback storage access, local/session storage namespaces, storage change listeners, runtime message listeners, and an asynchronous native message channel.
- `RobotContentRuntimeBridge.kt`: narrow JavaScript interface. It forwards only the explicit Pocket Option page commands; raw auth payloads, cookies, and session credentials are not accepted. Order placement is explicitly blocked until SENSEI has its own authorization gate and DEMO reconciliation.
- `RobotCommandRouter.dispatchContentMessage`: sends dashboard messages into the isolated content world and returns the content listener's response through the native bridge.
- `SenseiDashboardNativeBridge.commandContent` and the dashboard compatibility runtime now route CONNECT/DISCONNECT/SUBSCRIBE/GET_STATE/HISTORY/TRADE through the original content controller message listener instead of bypassing it and calling the page bridge directly.
- AndroidX WebKit was upgraded to 1.16.0; the terminal host requests a named `SENSEI_CONTENT` execution world and injects the runtime before the original content controller at document start when the source asset is present.
- The terminal status callback no longer overwrites a more specific bridge/authentication status after page load.

### Current hard boundary

The repository still does not contain the original `robot-dashboard/content.js` or `robot-dashboard/page-bridge.js` source assets. The host now detects this and reports that the original content controller is not included; it does not pretend the strategy engine is running. The original source archive remains available in the working analysis environment, but the current GitHub connector cannot transfer a local binary/archive directly into repository assets. Until the source files are actually committed, this is Android runtime groundwork, not a completed full port. The remaining message families for market-cache snapshots, server signal subscriptions, tester history and SENSEI trade authorization also require their real implementations; unsupported operations must continue to fail explicitly.

Build note: workflow run `50808402692` compiled the first isolated-world host/runtime changes and uploaded artifact `17440509365`. Later message-dispatch refinements and the 0.4.3 version bump were committed after that run, so they still require a fresh CI build before the newer APK can be called verified.


## Source archive packaging hook (0.4.4)

The archive was committed at the repository root as `robot-source.zip` (5,631,010 bytes).
Workflow run `50812248936` completed successfully: unit tests, Android build and artifact
upload all passed. Artifact `17442736518` was inspected after download; the APK contains
the original `dashboard.html`, `dashboard.js`, `dashboard.css`, `content.js`,
`page-bridge.js` and `i18n-bundled.js` under `assets/robot-dashboard/`.
The archive itself is not copied into the APK; Gradle extracts approved root-level files
and ignores the duplicate `ext/` subtree.

### Shared Android storage work

A native `SenseiSharedStorageBridge` now provides a common on-device key/value store
to both the dashboard WebView and the Pocket Option WebView. Both Chrome-compatibility
runtimes use it when the interface is available, with localStorage fallback. This
addresses the separate-origin problem that otherwise kept dashboard strategy settings
isolated from the content controller's storage. Cross-WebView change notifications
and the remaining background-worker message handlers still need implementation.

### Verified boundary after archive packaging

The APK packaging and source presence are verified, but this is not yet a full feature-
parity port. The Chrome MV3 background service worker is not running as-is in Android;
its required local handlers still need native/runtime replacements. The strategy tester,
market-cache bridge to live snapshots, diagnostics/ledger handlers, and SENSEI-owned
trade authorization are not all complete. Automatic trade execution remains blocked.
A successful compile does not prove Pocket Option authentication, live OTC ticks,
strategy signals, tester results or order execution. Those require runtime tests and
real implementations before any LIVE or auto-trading status is shown.


## Shared storage and dashboard handler pass (0.4.5)

- Added `SenseiSharedStorageBridge` backed by Android SharedPreferences, exposed
  only to the trusted local dashboard WebView. It is deliberately not exposed to the
  Pocket Option page, preventing broker-page JavaScript from reading dashboard storage.
- Dashboard settings are mirrored through a narrow native router into the isolated
  content world's local storage. The content runtime emits Chrome-compatible
  `storage.onChanged` events for those mirrored updates.
- The content controller therefore receives strategy/config changes without exposing
  the native storage interface or dashboard data to the broker page.
- Dashboard state sync is local-only; `PT_SERVER_SYNC` does not contact the original
  vendor backend or fabricate a server session.
- Routed original content-controller commands for broker statistics, diagnostics,
  log clearing and tester history collection through the isolated message listener.
- Added local-only profit-stat and trade-ledger storage handlers. These are local
  records, not proof of broker settlement or execution.

Still incomplete: the original MV3 background service worker is not running on
Android. Server-signal subscriptions, server-side tester jobs, remote control,
affiliate/partner integrations, and trade execution remain disabled or unavailable.
The Strategy Tester cannot claim server-backed results without a SENSEI-owned tester
engine. Market snapshots are parsed locally by the original content controller, but
the original server-signal evaluation pipeline is not connected to a replacement
SENSEI service. Auto-trading remains disabled pending an independently validated
SENSEI order gate and DEMO order reconciliation.


### Storage boundary hardening

The native SharedPreferences JavaScript interface is attached only to the local
`file:///android_asset/` dashboard WebView. The broker WebView receives no direct
storage interface. Dashboard storage changes are mirrored through
`SenseiDashboardNative.syncStorage*` and delivered as a scoped
`STORAGE_SYNC` event to the isolated content world. This keeps broker-page scripts
outside the dashboard storage trust boundary.
