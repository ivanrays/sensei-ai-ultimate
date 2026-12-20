# SENSEI — mobile-first OTC analytics web platform

This is a standalone browser application in `web-platform/`. It is not the Android APK.

## Stack
- React + TypeScript + Vite
- Lightweight Charts (Apache-2.0) for chart rendering
- Lucide icons
- Responsive, mobile-first UI

## Run
```bash
cd web-platform
npm install
npm run dev
npm run build
```

## Important market-data status
The initial UI uses clearly labeled illustrative demo candles only. It does **not** claim to show live OTC prices.
Pocket Option OTC prices are broker-specific. A real feed requires a lawful, stable source and verification of its terms, access method, reconnect behavior, history depth, timestamp semantics, and symbol mapping. Do not substitute ordinary Forex prices for OTC.
The unofficial BinaryOptionsTools-v2 project is a technical research candidate, but its custom license restricts commercial use without written permission. It must not be embedded in a paid service unless permission is obtained.
The application will consume a provider-neutral backend contract. The frontend must never contain broker SSIDs, API keys, or other secrets.

## Planned modules
1. Market feed adapter and server-side candle aggregation (UTC boundaries)
2. Instrument directory and live market status
3. Strategy registry with configurable parameters
4. Historical backtesting with out-of-sample validation
5. Signal journal and transparent performance statistics
6. Admin console, users, roles and platform settings

## Safety
Signals are analytical outputs, not guarantees. Strategy metrics must be calculated from actual historical data and include sample size and test period.