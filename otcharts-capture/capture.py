#!/usr/bin/env python3
"""Bounded, read-only browser capture for OTCharts."""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import time
import zipfile
from datetime import datetime, timezone
from pathlib import Path
from urllib.parse import urlparse, urlunparse, parse_qsl, urlencode

from playwright.sync_api import sync_playwright

MAX_BODY = 20 * 1024 * 1024
MAX_TOTAL = 250 * 1024 * 1024
ALLOWED_HOSTS = {"otcharts.com", "www.otcharts.com"}
SENSITIVE = re.compile(r"(authorization|cookie|token|secret|password|api[_-]?key|session)", re.I)
CAPTURE_TYPES = (
    "text/html", "text/css", "javascript", "json", "xml",
    "font/", "image/", "application/wasm"
)

INIT_SCRIPT = r"""
(() => {
  if (window.__otCaptureInstalled) return;
  window.__otCaptureInstalled = true;
  window.__otCaptureEvents = [];
  const push = (kind, data) => {
    try {
      const row = {at: new Date().toISOString(), kind, ...data};
      window.__otCaptureEvents.push(row);
      if (window.__otCaptureEvents.length > 12000) window.__otCaptureEvents.shift();
    } catch (_) {}
  };
  const NativeES = window.EventSource;
  if (NativeES) {
    const originalAdd = NativeES.prototype.addEventListener;
    NativeES.prototype.addEventListener = function(type, listener, options) {
      if (typeof listener === "function") {
        const wrapped = function(ev) {
          push("sse", {
            url: this.url, event_type: ev.type,
            last_event_id: ev.lastEventId || "",
            data: typeof ev.data === "string" ? ev.data.slice(0, 20000) : ""
          });
          return listener.call(this, ev);
        };
        return originalAdd.call(this, type, wrapped, options);
      }
      return originalAdd.call(this, type, listener, options);
    };
    const originalOnMessage = Object.getOwnPropertyDescriptor(NativeES.prototype, "onmessage");
    if (originalOnMessage && originalOnMessage.set) {
      Object.defineProperty(NativeES.prototype, "onmessage", {
        configurable: true,
        get: originalOnMessage.get,
        set(fn) {
          if (typeof fn !== "function") return originalOnMessage.set.call(this, fn);
          return originalOnMessage.set.call(this, function(ev) {
            push("sse", {url: this.url, event_type: ev.type,
              last_event_id: ev.lastEventId || "",
              data: typeof ev.data === "string" ? ev.data.slice(0, 20000) : ""});
            return fn.call(this, ev);
          });
        }
      });
    }
  }
  push("instrumentation", {event_source_available: !!NativeES});
})();
"""

def clean_url(url: str) -> str:
    try:
        p = urlparse(url)
        safe = []
        for k, v in parse_qsl(p.query, keep_blank_values=True):
            safe.append((k, "[REDACTED]" if SENSITIVE.search(k) else v))
        return urlunparse((p.scheme, p.netloc, p.path, p.params, urlencode(safe), ""))
    except Exception:
        return url[:2000]

def safe_json_scrub(value):
    if isinstance(value, dict):
        return {k: ("[REDACTED]" if SENSITIVE.search(str(k)) else safe_json_scrub(v))
                for k, v in value.items()}
    if isinstance(value, list):
        return [safe_json_scrub(v) for v in value]
    return value

def write_jsonl(path: Path, row: dict):
    with path.open("a", encoding="utf-8") as f:
        f.write(json.dumps(row, ensure_ascii=False) + "\n")

def resource_path(root: Path, url: str, content_type: str) -> Path:
    p = urlparse(url)
    host = re.sub(r"[^a-zA-Z0-9._-]", "_", p.netloc or "unknown")
    raw = p.path.strip("/") or "index"
    parts = [re.sub(r"[^a-zA-Z0-9._-]", "_", x) for x in raw.split("/") if x]
    name = parts[-1]
    if "." not in name:
        ext = ".bin"
        if "javascript" in content_type: ext = ".js"
        elif "json" in content_type: ext = ".json"
        elif "css" in content_type: ext = ".css"
        elif "html" in content_type: ext = ".html"
        parts[-1] = name + ext
    digest = hashlib.sha1(clean_url(url).encode()).hexdigest()[:10]
    target = root / "bodies" / host / Path(*parts[:-1]) / (parts[-1] + "." + digest)
    target.parent.mkdir(parents=True, exist_ok=True)
    return target

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("url")
    ap.add_argument("--duration", type=int, default=120)
    ap.add_argument("--out", default="capture")
    args = ap.parse_args()

    parsed = urlparse(args.url)
    if parsed.scheme != "https" or parsed.hostname not in ALLOWED_HOSTS:
        raise SystemExit("For safety, this capture build only permits https://otcharts.com.")
    duration = max(30, min(args.duration, 300))
    root = Path(args.out)
    root.mkdir(parents=True, exist_ok=True)
    started = datetime.now(timezone.utc).isoformat()
    requests_file = root / "requests.jsonl"
    responses_file = root / "responses.jsonl"
    errors_file = root / "browser-errors.jsonl"
    events_file = root / "sse-events.jsonl"
    manifest = {
        "target": clean_url(args.url), "started": started,
        "duration_seconds": duration, "capture_limits": {
            "max_single_body_bytes": MAX_BODY, "max_total_body_bytes": MAX_TOTAL
        }, "saved_bodies": [], "skipped_bodies": []
    }
    total_bytes = 0
    seen_requests = set()
    seen_responses = set()

    with sync_playwright() as p:
        browser = p.chromium.launch(headless=True, args=["--disable-dev-shm-usage"])
        context = browser.new_context(
            viewport={"width": 1440, "height": 1000},
            ignore_https_errors=False,
            service_workers="allow"
        )
        context.add_init_script(INIT_SCRIPT)
        page = context.new_page()

        def on_request(req):
            key = (req.method, req.url, req.resource_type)
            if key in seen_requests: return
            seen_requests.add(key)
            write_jsonl(requests_file, {
                "at": datetime.now(timezone.utc).isoformat(),
                "method": req.method, "url": clean_url(req.url),
                "resource_type": req.resource_type,
                "post_data_present": bool(req.post_data),
                "post_data_length": len(req.post_data or "")
            })

        def on_response(resp):
            nonlocal total_bytes
            req = resp.request
            key = (req.method, resp.url, resp.status)
            if key in seen_responses: return
            seen_responses.add(key)
            headers = {}
            try:
                raw_headers = resp.all_headers()
                headers = {k: v for k, v in raw_headers.items()
                           if not SENSITIVE.search(k)}
            except Exception:
                pass
            ctype = headers.get("content-type", "").lower()
            row = {
                "at": datetime.now(timezone.utc).isoformat(),
                "url": clean_url(resp.url), "status": resp.status,
                "resource_type": req.resource_type,
                "content_type": ctype,
                "headers": {k: v[:500] for k, v in headers.items()
                            if k in ("content-type", "content-length", "cache-control", "last-modified")},
                "body_saved": False
            }
            if "text/event-stream" in ctype:
                row["stream_note"] = "SSE body not buffered; events are captured by page instrumentation."
                write_jsonl(responses_file, row)
                return
            if not any(t in ctype for t in CAPTURE_TYPES):
                write_jsonl(responses_file, row)
                return
            try:
                length = int(headers.get("content-length", "0") or "0")
            except ValueError:
                length = 0
            if length > MAX_BODY or total_bytes >= MAX_TOTAL:
                row["skip_reason"] = "size_limit"
                manifest["skipped_bodies"].append({"url": clean_url(resp.url), "reason": "size_limit"})
                write_jsonl(responses_file, row)
                return
            try:
                body = resp.body()
                if len(body) > MAX_BODY or total_bytes + len(body) > MAX_TOTAL:
                    row["skip_reason"] = "size_limit_after_read"
                    manifest["skipped_bodies"].append({"url": clean_url(resp.url), "reason": row["skip_reason"]})
                else:
                    # Scrub JSON payloads before writing; never store auth/cookie headers.
                    if "json" in ctype:
                        try:
                            parsed_body = json.loads(body.decode("utf-8"))
                            body = json.dumps(safe_json_scrub(parsed_body), ensure_ascii=False).encode("utf-8")
                        except Exception:
                            pass
                    target = resource_path(root, resp.url, ctype)
                    target.write_bytes(body)
                    total_bytes += len(body)
                    row["body_saved"] = True
                    row["saved_as"] = str(target.relative_to(root))
                    row["bytes"] = len(body)
                    manifest["saved_bodies"].append({"url": clean_url(resp.url),
                        "path": row["saved_as"], "bytes": len(body), "content_type": ctype})
            except Exception as e:
                row["body_error"] = str(e)[:300]
            write_jsonl(responses_file, row)

        def on_failed(req):
            write_jsonl(errors_file, {
                "at": datetime.now(timezone.utc).isoformat(),
                "url": clean_url(req.url), "resource_type": req.resource_type,
                "failure": (req.failure or "unknown")[:500]
            })

        page.on("request", on_request)
        page.on("response", on_response)
        page.on("requestfailed", on_failed)
        page.on("pageerror", lambda e: write_jsonl(errors_file, {"kind":"pageerror","message":str(e)[:1000]}))
        page.on("console", lambda m: write_jsonl(errors_file, {"kind":"console","type":m.type,"message":m.text[:1000]}) if m.type == "error" else None)

        try:
            page.goto(args.url, wait_until="domcontentloaded", timeout=90000)
            try:
                page.wait_for_load_state("networkidle", timeout=15000)
            except Exception:
                pass
            end = time.time() + duration
            last_count = 0
            while time.time() < end:
                try:
                    events = page.evaluate("""() => {
                      const a = window.__otCaptureEvents || [];
                      const n = window.__otCaptureFlushed || 0;
                      window.__otCaptureFlushed = a.length;
                      return a.slice(n);
                    }""")
                    for ev in events:
                        write_jsonl(events_file, ev)
                    last_count += len(events)
                except Exception:
                    pass
                try:
                    page.evaluate("window.scrollTo(0, document.body.scrollHeight)")
                    page.evaluate("window.scrollTo(0, 0)")
                except Exception:
                    pass
                time.sleep(1)

            try:
                (root / "page.html").write_text(page.content(), encoding="utf-8")
                page.screenshot(path=str(root / "screenshot.png"), full_page=True)
            except Exception as e:
                write_jsonl(errors_file, {"kind":"final_snapshot","message":str(e)[:1000]})
            try:
                info = page.evaluate("""() => ({
                  title: document.title, url: location.href,
                  ready_state: document.readyState,
                  links: [...document.querySelectorAll('a[href]')].slice(0,500).map(a=>a.href),
                  scripts: [...document.scripts].map(s=>s.src).filter(Boolean),
                  performance_resources: performance.getEntriesByType('resource').slice(0,3000).map(x=>({
                    name:x.name, initiatorType:x.initiatorType, duration:x.duration,
                    transferSize:x.transferSize, decodedBodySize:x.decodedBodySize
                  }))
                })""")
                (root / "page-info.json").write_text(json.dumps(info, ensure_ascii=False, indent=2), encoding="utf-8")
            except Exception:
                pass
        except Exception as e:
            write_jsonl(errors_file, {"kind":"navigation","message":str(e)[:1500]})
        finally:
            try:
                events = page.evaluate("""() => {
                  const a = window.__otCaptureEvents || [];
                  const n = window.__otCaptureFlushed || 0;
                  window.__otCaptureFlushed = a.length;
                  return a.slice(n);
                }""")
                for ev in events:
                    write_jsonl(events_file, ev)
            except Exception:
                pass
            browser.close()

    manifest["finished"] = datetime.now(timezone.utc).isoformat()
    manifest["total_saved_bytes"] = total_bytes
    manifest["sse_event_lines"] = sum(1 for _ in events_file.open(encoding="utf-8")) if events_file.exists() else 0
    (root / "manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")

    zip_path = root / "otcharts-capture.zip"
    with zipfile.ZipFile(zip_path, "w", zipfile.ZIP_DEFLATED) as z:
        for f in root.rglob("*"):
            if f.is_file() and f != zip_path:
                z.write(f, f.relative_to(root))
    print(f"Capture complete: {len(manifest['saved_bodies'])} bodies, {total_bytes} bytes")
    print(f"Archive: {zip_path}")

if __name__ == "__main__":
    main()
