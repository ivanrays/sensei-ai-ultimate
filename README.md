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

## Important integration status
The screen image pipeline does **not yet reconstruct verified numeric OHLC prices from chart pixels**. It now produces tentative price-mapped candle geometry candidates for diagnostics, but body open/close semantics, wick detection, candle identity, and axis-label OCR still require validation on real chart layouts. The provisional OHLC reconstructor and HH/HL/LH/LL sequence diagnostics are diagnostic only and are deliberately not connected to the live signal engine or notification path. The market-structure and expiry modules are ready to process verified OHLC input, but they are not yet fed by the screenshot recognizer. The confluence score is a count of rule matches, not a probability of winning. Its preliminary bias remains diagnostic and must not be presented as a live signal. Therefore the app must not present these results as live chart signals.

Footprint OCR and colored-pixel ratios are experimental visual diagnostics. They are not exchange-level order flow, true centralized forex volume, or proof of absorption. The screen OCR path is deliberately prevented from issuing directional CALL/PUT alerts until Bid/Ask mapping, data provenance, and recognition accuracy are validated.

## Validation
Run `./gradlew testDebugUnitTest` and `./gradlew assembleDebug`, or use the **Build Android APK** GitHub Actions workflow. The APK artifact is named `sensei-ai-ultimate-debug`.

## Safety and limitations
- Android asks the user to approve screen capture. Secure/DRM-protected screens may appear blank.
- Only visible on-screen chart history can be analyzed.
- Forex spot volume is fragmented by venue; any volume/order-flow metric must identify its source.
- No win rate or profit is guaranteed. Validate on historical and live demo data before considering real-money use.

## OTCharts API integration (read-only)
- Added a native HTTPS client for `GET /v1/candles` using an OTCharts Bearer API key.
- The app can request up to 120 candles for EURUSD_otc (or another supported symbol) at 1m, 3m, 5m or 15m and pass validated OHLC to the existing rule-based engine.
- Chart timeframe is selected independently from the expiry hint; the current research heuristic suggests two chart candles only when market structure and volatility checks pass.
- The API key is entered at runtime, masked, not written to SharedPreferences, and not logged. Do not share it in chat or commit it to source control.
- The free OTCharts tier currently documents historical REST access but no live stream. This integration is a manual candle refresh, not a real-time feed and not automatic execution.
- A directional assessment is experimental and is not a win probability or guarantee. Validate on demo data before any real-money use.
