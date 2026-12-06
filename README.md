# SENSEI AI ULTIMATE

Android-first visual market-analysis prototype.

## Current milestone
- Native Android app shell.
- User-approved Android MediaProjection screen capture.
- Foreground notification while capture is active.
- GitHub Actions workflow builds a debug APK.

## Not implemented yet
Chart/Footprint recognition and trade-signal generation are not implemented. The capture service currently acquires and releases frames without inventing market data or producing unvalidated CALL/PUT predictions.

## Build
Run the **Build Android APK** workflow in GitHub Actions. The APK artifact is named `sensei-ai-ultimate-debug`.

## Important limitations
- Android displays a system consent prompt before screen capture.
- Captured content remains on-device in this prototype.
- Forex spot volume is fragmented by venue; any volume/order-flow metric must identify its source.
- Signals are probabilistic and must be validated on historical and live demo data. No win rate or profit is guaranteed.
