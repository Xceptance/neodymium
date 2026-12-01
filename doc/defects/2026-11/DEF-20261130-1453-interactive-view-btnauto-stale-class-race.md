# [DEF-20261130-1453] Interactive View UI Tests Assert Stale `btn-primary` Class on `#btnAuto` Causing Breakpoint Auto-Run Race

- **Status:** `Resolved`
- **Opened:** 2026-11-30 14:47
- **Closed:** 2026-11-30 14:53
- **Component:** `neodymium-core` (`InteractiveViewExecutionEdgeCasesTest`, `InteractiveViewStateTest`)
- **Scope:** `Test/Harness` & `Concurrency`
- **Issue:** GitLab #187
- **Symptom:**
  `InteractiveViewExecutionEdgeCasesTest.testMultipleBreakpointsAutoRunSequence` intermittently fails in CI (e.g., Jenkins build #313) with:
  - `Element should have css class "active" {.step-card[data-step-idx='3']}` (`Actual value: class="step-card include-lvl-1 no-details-pending"`, `Timeout: 10s`), with no `RUN` action ever received by `InteractiveConsoleEngine` after pausing at Step 1.
- **Root Cause:**
  1. `syncAutoButton()` in `interactive_console.js` toggles `#btnAuto` between `btn-pause-orange` (auto-run active) and `btn-auto-blue` (auto-run stopped) and never applies `btn-primary`.
  2. Both `InteractiveViewExecutionEdgeCasesTest` (lines 110, 117) and `InteractiveViewStateTest` (line 185) asserted `btnAuto.shouldNotHave(Condition.cssClass("btn-primary"))`, which always succeeded immediately regardless of `isAutoMode`.
  3. Because the backend emits SSE `state` before SSE `pause` when advancing to a breakpoint step, `step1` receives CSS class `active` before `triggerAutoRunCheck()` turns `isAutoMode` off. The vacuous `btn-primary` check passed immediately and the subsequent `jsClick(btnAuto)` executed while `isAutoMode` was still `true`, toggling auto-run OFF instead of re-arming it.
- **Detection Gap ("What did we miss?"):**
  When `#btnAuto` styling was changed from `btn-primary` to `btn-pause-orange` / `btn-auto-blue`, the negative assertion `shouldNotHave(Condition.cssClass("btn-primary"))` continued to pass vacuously. Locally, the SSE `pause` event usually arrived before the second `jsClick(btnAuto)`, masking the race condition until CI load widened the gap between `state` and `pause`.
- **Resolution:**
  1. Updated `InteractiveViewExecutionEdgeCasesTest.testMultipleBreakpointsAutoRunSequence` to assert `btn-auto-blue` + not `btn-pause-orange` at both breakpoint pauses (Step 1 and Step 3), waiting deterministically for `triggerAutoRunCheck()` to turn auto-run off after the `pause` SSE event.
  2. Updated `InteractiveViewStateTest` with the same real CSS class assertions (`btn-auto-blue` + not `btn-pause-orange`) so auto-run stop verification is no longer vacuous.
- **Safety Net Added:**
  - Executed repeated targeted runs of `InteractiveViewExecutionEdgeCasesTest` and `InteractiveViewStateTest` in `neodymium-core` via Maven Surefire.
