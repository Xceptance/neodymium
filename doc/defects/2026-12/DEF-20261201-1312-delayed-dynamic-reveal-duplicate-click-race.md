# [DEF-20261201-1312] Delayed Dynamic Reveal Duplicate Click & Replay `setTimeout` Race

- **Status:** `Resolved`
- **Opened:** 2026-12-01 12:54
- **Closed:** 2026-12-01 13:12
- **Component:** `neodymium-core` (`ExecutionContext`, `ExecuteActionsStep`, `StateMachineRunner`, `AgentToolLoopStep`), `neodymium-test-server` (`dynamic-reveal-delayed.html`, `dynamic-reveal.html`)
- **Scope:** `Core Engine`, `Prompt/AI` & `Test/Harness`
- **Issue:** Jenkins Build `#310` (`A3 — DynamicRevealDelayedSandboxLiveTest#testDynamicRevealDelayedLive[3]`)
- **Symptom:**
  In `org.neodymium.ai.integration.sandbox.live.DynamicRevealDelayedSandboxLiveTest#testDynamicRevealDelayedLive[3]` (`REPLAY_WITH_HEALING`), Step `#5` (`Verify that #promo-status-delayed shows "Coupon DISCOUNT applied successfully!"`) failed with `Expected text/pattern "Coupon DISCOUNT applied successfully!" was not found on selector "#promo-status-delayed" within 3000ms. (Actual element text: "Invalid coupon code: empty")`.
- **Root Cause:**
  1. `DomQuiescenceWatcher` monitors DOM mutations (`MutationObserver`) and `fetch`/`XMLHttpRequest` requests with a `150 ms` quiet window, not pure JS `setTimeout` timers (`300–900 ms` in `dynamic-reveal-delayed.html`). Thus quiescence returned before `#coupon-field-delayed` was inserted into the DOM, giving Step `#3` (`Type DISCOUNT into the coupon input field`) a Turn 1 DOM with no input element.
  2. `AgentToolLoopStep` provided zero awareness of the immediately preceding completed step (`Click the link with text "Have a promo code?"`) and no Rule 1 guidance to refresh the DOM via `request_context` before re-triggering an earlier step's link. During live recording, Step `#3` therefore re-clicked `#promo-toggle-delayed` before typing `"DISCOUNT"`, recording `[click("#promo-toggle-delayed"), fill(..., "DISCOUNT")]`.
  3. `dynamic-reveal-delayed.html` (and `dynamic-reveal.html`) attached a non-idempotent click listener that scheduled a fresh `setTimeout` on every click and overwrote `container.innerHTML`. During zero-delay replay (`[3]`), Timer #1 (from Step `#2`) revealed the input first, `fill` typed `"DISCOUNT"`, and Timer #2 (from Step `#3`'s extra recorded click) then fired and replaced `container.innerHTML` with a brand-new empty input, wiping `"DISCOUNT"` before Step `#4` clicked Apply.
- **Detection Gap ("What did we miss?"):**
  `DynamicRevealSandboxMockTest` drove `testDynamicRevealRandomDelay` using deterministic mocked `CONTINUE`/`SUCCESS` tool responses directly on the delayed fixture and never exercised a sequential multi-step Turn 1 empty-DOM scenario where Step `#2`'s `300–900 ms` JS timer had not yet fired when Step `#3` started, nor repeat clicks racing on `container.innerHTML`.
- **Resolution:**
  1. Added a `revealTriggered` one-shot idempotency guard to the click handlers in `dynamic-reveal-delayed.html` and `dynamic-reveal.html` so repeat clicks cannot schedule overlapping `setTimeout` callbacks that wipe user input.
  2. Added `ExecutionContext.KEY_LAST_COMPLETED_STEP_INSTRUCTION` and `ExecuteActionsStep.updateLastCompletedStepInstruction(...)` to store a sanitized instruction summary (`DefaultActionSanitizer`) after each cleanly completed step (in both `endHookStep` and `isBypassed`) and clear it on failed/skipped steps (also cleared in `StateMachineRunner` bug/optional recovery branches so failed steps never leave stale context).
  3. Surfaced `### Immediately Preceding Completed Step:` in `AgentToolLoopStep` Turn 1 `userPrompt` when present, and updated **Rule 1 (`SCOPE & FAIL-FAST DISCIPLINE`)** to direct the agent not to re-execute actions already completed by the immediately preceding step and instead invoke `request_context` when an expected target from a prior step is not yet visible in the initial DOM.
- **Safety Net Added:**
  - `AgentToolLoopStepTest#testPrecedingCompletedStepContextIncludedInTurn1PromptAndRule1GuidancePresent`
  - `AgentToolLoopStepTest#testPrecedingCompletedStepSectionOmittedWhenAbsent`
  - `ExecuteActionsStepTest#testCompletedStepRecordsSanitizedLastCompletedStepInstructionAndFailedOptionalClearsIt`
  - Verified with targeted AI unit tests (`mvn -B test -pl neodymium-core -Dtest="AgentToolLoopStepTest,ExecuteActionsStepTest,StateMachineRunnerTest"`, 163 tests, 0 failures, 0 errors) and `mvn -B test -pl neodymium-e2e-tests -Dtest="org.neodymium.ai.integration.sandbox.mock.DynamicRevealSandboxMockTest"` (12 tests, 0 failures, 0 errors).
