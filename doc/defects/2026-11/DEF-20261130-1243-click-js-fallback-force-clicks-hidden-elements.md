# [DEF-20261130-1243] Click Tool & ClickAction JS Fallback Force-Clicks Hidden `display:none` Elements

- **Status:** `Resolved`
- **Opened:** 2026-11-30 11:44
- **Closed:** 2026-11-30 12:52
- **Component:** `neodymium-core` (`BrowserToolProvider`, `ClickAction`, `ClickFallbackGuard`)
- **Scope:** `Framework`
- **Symptom:**
  When a locator matches a hidden (`display: none`) DOM element, `BrowserToolProvider`'s `click` tool and `ClickAction` swallow the visibility `AssertionError` thrown by `shouldBe(Condition.visible)` and unconditionally execute `Selenide.executeJavaScript("arguments[0].click();", el)`, firing the hidden element's click handler and reporting `SUCCESS`. Observed in Jenkins live AI builds #304 and #310 on `OrdinalIntegrationTest#testClickSecondVisibleItemAfterFiltering`, where `click(selector="#filtered-orders >> li >> nth=1")` force-clicked hidden `<li style="display: none;">Archived Order #402</li>` (`Selected Archived Order #402`) instead of failing visibility so the agent could self-correct to `:visible` (`Selected Active Order #403`).
- **Root Cause:**
  1. In `BrowserToolProvider.executeElementClick()` (lines 682–697), the non-intercepted fallback branch checked only `disabled`/`!enabled` before invoking `Selenide.executeJavaScript("arguments[0].click();", el)`, completely ignoring that `el.shouldBe(Condition.visible)` had failed because the element was hidden.
  2. In `ClickAction.execute()` (lines 180–190), the catch block unconditionally invoked `Selenide.executeJavaScript("arguments[0].click();", element)` without visibility, interception, existence, or disabled checks, and swallowed all fallback exceptions inside an empty `catch (Throwable ignored)`. Additionally, lines 161–174 clicked `parentElement` for `sr-only`/`screen-reader-text` anchors even when inside a `display: none` or `visibility: hidden` ancestor.
- **Detection Gap ("What did we miss?"):**
  1. `BrowserToolsTest` only asserted `click` failure on disabled elements and had no headless-browser test asserting that clicking a `display: none` or `visibility: hidden` element fails without firing its click handler.
  2. `ClickIntegrationTest#testClickHiddenElementFallback` explicitly asserted that clicking a `display: none` button succeeded via JS fallback, masking the regression and conflicting with visibility-enforced user interaction semantics.
- **Resolution:**
  1. Added `ClickFallbackGuard` in `org.neodymium.ai.executor.selenide` centralizing interception detection (`isClickIntercepted`), non-waiting existence/disabled/visibility checks, DOM/Shadow-DOM computed-style inspection (`evaluateHiddenClickFallback`), allowlisted accessibility (`sr-only`, `screen-reader-text`, `visually-hidden` without `display: none`/`visibility: hidden|collapse`) and custom checkable (`<input type="checkbox|radio">` with a visually rendered `<label>` or visible non-hidden container) fallback eligibility, and actionable `AssertionError` generation advising `:visible` (`buildHiddenElementClickError`).
  2. Updated `BrowserToolProvider.executeElementClick()` and `ClickAction.execute()` to route JS click fallbacks through `ClickFallbackGuard.executeGuardedJsClickFallback()` and guard `ClickAction`'s `sr-only`/`screen-reader-text` anchor parent-click via `ClickFallbackGuard.isVisuallyHiddenAccessibilityAnchor()`.
  3. Updated `ClickIntegrationTest#testClickHiddenElementFallback` to `testClickHiddenElementFailure` asserting `ConclusiveFailureException` and unchanged `#result`.
- **Safety Net Added:**
  - Added unit tests in `ClickFallbackGuardTest` covering interception classification, actionable hidden-element error formatting, and fail-closed null element guards.
  - Added headless Chrome regression tests in `BrowserToolsTest` (`testClickToolRejectsHiddenOrdinalItemAndAllowsVisiblePseudo`, `testClickToolAndClickActionRejectHiddenCssVariantsWithoutFiringHandlers`, `testClickToolAndClickActionPreserveAllowlistedFallbacks`) covering both `click` tool and `ClickAction` across `display: none` (including `#filtered-orders >> li >> nth=1` vs `#filtered-orders >> li:visible >> nth=1`), hidden ancestors, `visibility: hidden`, `opacity: 0`, hidden `sr-only` / hidden checkbox-in-hidden-container rejection, custom-styled checkboxes with visible labels, legitimate `sr-only` controls, intercepted visible clicks, and disabled/missing elements.
