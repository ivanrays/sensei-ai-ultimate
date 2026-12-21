# SENSEI AI ULTIMATE

Android-first on-screen chart-analysis prototype.

## Implemented
- Android MediaProjection screen capture with user consent.
- Foreground service and live frame diagnostics.
- First-pass visual detection of colored candle-body candidates, spacing/height geometry, and tentative neutral-pixel wick candidates; wick pixels must cross the candle center, remain narrow, and be contiguous with the candle body so distant grid/axis lines are not attached as wicks.
- OCR scan of the right-side price-axis strip; a linear pixel-to-price calibration is accepted only with at least three monotonic labels and a bounded fit residual. Repeated identical OCR rows within a two-pixel tolerance are merged; conflicting prices assigned to the same row invalidate calibration.
- Per-candle pixel geometry candidates (body boundaries and tentative wick endpoints) mapped through the validated axis calibration without extrapolating outside its visible range.
- A conservative provisional OHLC candidate reconstructor that requires an unambiguous candle color, both detected wick endpoints, valid price bounds, unique candle positions, and at least 80% accepted candidates (minimum five).
- A candle-sequence validator that checks at least 12 ordered candidates and horizontal spacing consistency before showing HH/HL, LH/LL, range, or unclear market-structure diagnostics.
- Footprint OCR prototype for visible Bid/Ask-style columns; OCR pairing remains heuristic and source-dependent.
- Footprint OCR shown as visual diagnostics only; unvalidated Bid/Ask interpretation does not generate CALL/PUT alerts.
- OHLC rule engine and a separate market-structure module for verified candle data:
  - swing highs/lows and HH/HL or LH/LL structure;
  - ATR-relative range checks;
  - possible wick rejection and failed-breakout descriptions;
  - possible breakout-retest diagnostics requiring a prior close beyond a confirmed swing level and a directional retest candle;
  - price-action impulse candidates based on range expansion, body size, and follow-through;
  - a confluence summary with separate CALL/PUT factor points and a conservative NO TRADE filter;
  - conservative expiry horizon hint only when sufficient verified OHLC and a clear trend are supplied.
- Unit tests for invalid/insufficient OHLC, expiry abstention, impulse filtering, breakout-retest detection, duplicate/conflicting and near-duplicate price-axis OCR rows, shared candle-color classification, directional wick rejection, and NO TRADE abstention when structure is unclear.
- GitHub Actions debug APK workflow.

## Strategy Studio

- Native Android strategy settings screen is available from the home screen.
- It includes strategy presets, market scope, asset mode, analysis timeframe, candle confirmation offset, AND/OR/score/group logic, higher-timeframe confirmation, indicator filters, independent expiry, stake, payout floor, session loss/profit limits, trade cap, and Martingale parameters.
- Settings are stored locally on the device. The auto-execution switch remains intentionally disabled until the original trading command bridge, account-mode checks, payout/expiry validation, and DEMO execution verification are ported. The settings screen is not itself an order executor.

## Important integration status
The screen image pipeline does **not yet reconstruct verified numeric OHLC prices from chart pixels**. It now produces tentative price-mapped candle geometry candidates for diagnostics, but body open/close semantics, wick detection, candle identity, and axis-label OCR still require validation on real chart layouts. The provisional OHLC reconstructor and HH/HL/LH/LL sequence diagnostics are diagnostic only and are deliberately not connected to the live signal engine or notification path. The market-structure and expiry modules are ready to process verified OHLC input, but they are not yet fed by the screenshot recognizer. The confluence score is a count of rule matches, not a probability of winning. Its preliminary bias remains diagnostic and must not be presented as a live signal. Therefore the app must not present these results as live chart signals.

Footprint OCR and colored-pixel ratios are experimental visual diagnostics. They are not exchange-level order flow, true centralized forex volume, or proof of absorption. The screen OCR path is deliberately prevented from issuing directional CALL/PUT alerts until Bid/Ask mapping, data provenance, and recognition accuracy are validated.


## Pocket Option OTC collector (integration added)

The Android app now includes an embedded Pocket Option terminal and a SENSEI market collector adapter derived from the permitted Pocket TRADE ROBOT market-data architecture.

- The collector is injected at document start in the Pocket Option WebView.
- It observes the terminal's market WebSocket, assembles Socket.IO binary attachments, reads the OTC asset catalogue, and uses a single helper history socket to request pairs sequentially.
- Only normalized symbol / timestamp / price records are sent to the SENSEI Worker.
- The collector token is entered once in the app and stored in private app preferences.
- Pocket Option login remains inside the local WebView. Passwords, cookies, account balances, orders, and auth payloads are not sent to SENSEI. The helper socket uses a local in-memory auth payload to request history from Pocket Option itself.

Open the app and tap **ПОДКЛЮЧИТЬ POCKET OPTION · СБОР КОТИРОВОК**. On first launch, enter the existing `COLLECTOR_INGEST_TOKEN` value from Cloudflare Worker settings, then sign in to Pocket Option in the embedded terminal.

**Validation status:** the Android integration has been added and the JavaScript adapter passes a syntax parse. It still requires a real-device test against a logged-in Pocket Option session before the feed can be described as verified LIVE. A successful APK build alone does not prove that the broker returns history on the helper socket.

## Validation
Run `./gradlew testDebugUnitTest` and `./gradlew assembleDebug`, or use the **Build Android APK** GitHub Actions workflow. The APK artifact is named `sensei-ai-ultimate-debug`.

## Safety and limitations
- Android asks the user to approve screen capture. Secure/DRM-protected screens may appear blank.
- Only visible on-screen chart history can be analyzed.
- Forex spot volume is fragmented by venue; any volume/order-flow metric must identify its source.
- No win rate or profit is guaranteed. Validate on historical and live demo data before considering real-money use.
