# [DEF-20261210-1039] Standalone Interactive Console Fails on Edge, Leaks Window on `holdBrowserOpen=true`, and Skips Teardown on Final-Pause Abort

- **Status:** `Resolved`
- **Opened:** 2026-12-10 10:33
- **Closed:** 2026-12-10 10:40
- **Component:** `neodymium-core` (`InteractiveConsoleServer`, `NeodymiumAiRunner`)
- **Scope:** `AI/Interactive-Console`
- **Issue:** GitLab #77
- **Symptom:**
  When running interactive tests in standalone mode (`-Dneodymium.ai.interactive=true` without Aura Manager):
  1. Configuring Microsoft Edge caused `InteractiveConsoleServer.openBrowser()` to fail Selenide driver initialization (`Class not found: MicrosoftEdge`), silently falling back to `Desktop.browse()` / OS opener (`xdg-open`) — opening the console as a standard browser tab that `stop()` could not close.
  2. Running with global `-Dselenide.holdBrowserOpen=true` (or `-Dselenide.remote=...`) leaked into `InteractiveConsoleServer`'s internal `SelenideConfig`, causing `CloseDriverCommand` to skip quitting the `--app=` Chrome window during `stop()` and clearing Selenide's internal driver handle before `stop()`'s `hasWebDriverStarted()` check.
  3. Triggering `ABORT` at the final `pause-final-*` prompt caused `NeodymiumAiRunner.afterEach()` to throw `RuntimeException(ConclusiveFailureException)` out of `finalizeManagedSession()`, bypassing `consoleServer.stop()` and leaving both the HTTP server and `--app=` browser window running after JUnit finished.
- **Root Cause:**
  1. `InteractiveConsoleServer.openBrowser()` passed `Neodymium.getBrowserName()` directly to `SelenideConfig.browser(...)` without mapping Neodymium's `"MicrosoftEdge"` / `"msedge"` identifier to Selenide's `"edge"`, and only applied `--app=<url>` for browser names containing `"chrome"`, omitting `EdgeOptions` `--app=<url>`. Additionally, `this.consoleDriver` was assigned before `open(url)` succeeded and was not cleared in the `catch` fallback block.
  2. `InteractiveConsoleServer` constructed `new SelenideConfig()` directly from JVM defaults without resetting `.holdBrowserOpen(false)` or `.remote(null)`. Furthermore, `stop()` invoked `driver.close()` (which in Selenide's `LazyDriver` disposes via `CloseDriverCommand` and clears `wd`) before checking `driver.hasWebDriverStarted()` to call `quit()`.
  3. `NeodymiumAiRunner.afterEach()` placed `consoleServer.stop()` inside the `try` block after `finalizeManagedSession()` rather than in the `finally` block, and `InteractiveConsoleServer.StopHandler` (`/api/stop`) invoked `System.exit(0)` without invoking `stop()`.
- **Detection Gap ("What did we miss?"):**
  Existing tests in `InteractiveConsoleServerTest` verified loopback binding, CORS origin filtering, and frontend JS/HTML/CSS behavior, while `NeodymiumAiRunnerTest` did not cover standalone `neodymium.ai.interactive=true` lifecycle teardown. Neither suite exercised `openBrowser()` configuration (`MicrosoftEdge`, `holdBrowserOpen`, `remote`), `stop()` driver termination, or `afterEach` cleanup upon `ABORT`.
- **Resolution:**
  1. Extracted `InteractiveConsoleServer.normalizeConsoleBrowserName(...)` and `InteractiveConsoleServer.createConsoleConfig(...)`: defaults null/blank to `"chrome"`, maps `"MicrosoftEdge"` / `"msedge"` (case-insensitive) to `"edge"`, sets `headless(false)`, `holdBrowserOpen(false)`, and `remote(null)`, and attaches `--app=<url>` via `ChromeOptions` or `EdgeOptions`. Cleared `this.consoleDriver = null` on Selenide startup failure in `openBrowser()`.
  2. Hardened `InteractiveConsoleServer.stop()` to snapshot the active `WebDriver` before calling `driver.close()`, quit any remaining driver handle if still started or if `driver.config().holdBrowserOpen()` prevented `CloseDriverCommand` from quitting, and wired `this::stop` into `StopHandler` so `POST /api/stop` cleans up before exiting.
  3. Updated `NeodymiumAiRunner` to store `"interactiveConsoleServer"` in `ExecutionContext` transient data before calling `consoleServer.openBrowser()`, and moved `consoleServer.stop()` into `afterEach()`'s `finally` block.
- **Safety Net Added:**
  - `neodymium-core`: Added `InteractiveConsoleServerTest` unit tests covering Edge `"MicrosoftEdge"` mapping + `--app=` capability configuration (`testCreateConsoleConfigMapsMicrosoftEdgeToEdgeWithAppFlag`), global `holdBrowserOpen`/`remote` isolation (`testCreateConsoleConfigIsolatesGlobalHoldBrowserOpenAndRemote`), and Selenide `LazyDriver`/`CloseDriverCommand` `quit()` verification via a zero-browser `WebDriverProvider` stub (`testStopQuitsConsoleDriverEvenWhenHoldBrowserOpenIsEnabled`, `testStopForceQuitsDriverEvenIfInjectedWithHoldBrowserOpenTrue`).
  - `neodymium-core`: Added `NeodymiumAiRunnerTest.testAfterEachStopsStandaloneConsoleServerWhenAbortedDuringFinalPause` verifying that aborting at `pause-final-*` propagates the abort exception while guaranteeing `consoleServer.stop()` quits the standalone driver and shuts down the HTTP server.
