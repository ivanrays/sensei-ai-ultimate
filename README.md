# SENSEI AI ULTIMATE

Android-first on-screen chart-analysis prototype.

## Implemented
- Android MediaProjection screen capture with user consent.
- Foreground service and live frame diagnostics.
- First-pass visual detection of colored candle-body candidates, spacing/height geometry, and tentative neutral-pixel wick candidates.
- OCR scan of the right-side price-axis strip; a linear pixel-to-price calibration is accepted only with at least three monotonic labels and a bounded fit residual.
- Footprint OCR prototype for visible Bid/Ask-style columns; OCR pairing remains heuristic and source-dependent.
- Conservative preliminary order-flow pressure assessment with notification cooldown.
- OHLC rule engine and a separate market-structure module for verified candle data:
  - swing highs/lows and HH/HL or LH/LL structure;
  - ATR-relative range checks;
  - possible wick rejection descriptions;
  - conservative expiry horizon hint only when sufficient verified OHLC and a clear trend are supplied.
- Unit tests for invalid/insufficient OHLC and expiry abstention.
- GitHub Actions debug APK workflow.

## Important integration status
The screen image pipeline does **not yet reconstruct numeric OHLC prices from chart pixels**. Price-axis OCR/calibration is currently diagnostic only; candle body/wick geometry has not yet been reliably paired with calibrated prices. The market-structure and expiry modules are ready to process verified OHLC input, but they are not yet fed by the screenshot recognizer. Therefore the app must not present their results as live chart signals.

Footprint OCR is an experimental visual estimate. It is not exchange-level order flow, true centralized forex volume, or proof of absorption. Preliminary CALL/PUT wording based on OCR imbalance is only a pressure observation and is not an entry instruction.

## Validation
Run `./gradlew testDebugUnitTest` and `./gradlew assembleDebug`, or use the **Build Android APK** GitHub Actions workflow. The APK artifact is named `sensei-ai-ultimate-debug`.

## Safety and limitations
- Android asks the user to approve screen capture. Secure/DRM-protected screens may appear blank.
- Only visible on-screen chart history can be analyzed.
- Forex spot volume is fragmented by venue; any volume/order-flow metric must identify its source.
- No win rate or profit is guaranteed. Validate on historical and live demo data before considering real-money use.
