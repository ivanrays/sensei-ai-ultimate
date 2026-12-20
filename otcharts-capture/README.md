# OTCharts Capture Tool

A bounded, read-only Playwright capture tool for inspecting the publicly delivered client-side resources and network traffic of OTCharts from a GitHub Actions runner. It does not bypass login, anti-bot controls, paywalls, or access restrictions.

## Run from Android

1. Open the **Actions** tab of this repository.
2. Select **Capture OTCharts**.
3. Tap **Run workflow**.
4. Keep the default URL and duration for the first run.
5. When it finishes, open the run and download the **otcharts-capture** artifact.
6. Upload the ZIP here for analysis.

The workflow runs in GitHub's hosted Linux environment, so no PC or Android installation is needed. GitHub Actions availability and quotas depend on repository/account settings.

## What is collected

- Page HTML and screenshot.
- Same-session HTTP request/response metadata.
- Available response bodies for HTML, JavaScript, CSS, JSON, fonts, and images, within size limits.
- EventSource/SSE event data observed by the page.
- Browser console errors and failed requests.
- A manifest describing captured resources and skipped oversized/streaming responses.

## Limits

This cannot retrieve OTCharts' private backend source code, database, internal feed implementation, or data the browser never receives. It does not save browser cookies, authorization headers, or local storage. SSE is recorded as events; the live stream itself is not stored as a never-ending response body.

Only use it on sites you are authorized to inspect. The initial workflow is restricted to `otcharts.com`.
