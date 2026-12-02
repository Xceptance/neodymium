# [DEF-20261201-1014] Assertion-Step `fail_step` Throws `ConclusiveFailureException` and `TimeoutIntegrationTest` Rejects `StepTimeoutExceededException`

- **Status:** `Resolved`
- **Opened:** 2026-12-01 09:57
- **Closed:** 2026-12-01 10:28
- **Component:** `neodymium-core` (`AgentToolLoopStep`), `neodymium-e2e-tests` (`TimeoutIntegrationTest`)
- **Scope:** `Framework` & `Test/Harness`
- **Issue:** GitLab `#183`
- **Symptom:**
  Observed in Jenkins builds #304 and #310:
  1. `AssertIntegrationTest#testAssertVisibilityFailure[1,2]` and `testAssertExistenceFailure[1,2]` failed `assertThrows(AssertionError.class, ...)` with `ConclusiveFailureException` when the LLM invoked `fail_step(...)` instead of an `assert_*` tool.
  2. `TimeoutIntegrationTest#testTimeoutFastFailureOnNonExistentElement[1]` (`(timeout:50ms)`) failed `assertThrows(AssertionError.class, ...)` with `StepTimeoutExceededException` (`Step timeout of 1s exceeded (elapsed: 2s)`) after Turn 1's `assert_element_state` returned a recoverable missing-element `ToolResult.error` and Turn 2 exceeded the 1s wall-clock ceiling.
- **Root Cause:**
  1. When first-class `fail_step` was introduced (`DEF-20261111-1045`), `AgentToolLoopStep` unconditionally threw checked `ConclusiveFailureException` (without checking `PlaybookStep.isAssertionStep()` or assertion context), breaking parity with Stop Criterion 2 (`AssertionError`) and `AiSession`'s `AssertionError` unwrapping contract. Similarly, plain-text failure conclusion with `hasUnresolvedAssertion == true` threw `ConclusiveFailureException`.
  2. `TimeoutIntegrationTest#testTimeoutFastFailureOnNonExistentElement` was tightened to `assertThrows(AssertionError.class, ...)` before both per-step wall-clock timeout enforcement (`DEF-20261021-1635`, mapping `(timeout:50ms)` to a 1s ceiling) and recoverable missing-element `ToolResult.error` handling in `assert_element_state` (`DEF-20261028-1246`). Because live LLM turns exceed 1s, Turn 2 deterministically triggers `StepTimeoutExceededException`.
- **Detection Gap ("What did we miss?"):**
  Unit tests for `fail_step` in `AgentToolLoopStepTest` and `FailFastAndNavigationGuardSandboxMockTest` only used action instructions (`"Click ..."`), never testing `fail_step` or plain-text unresolved-assertion exits on assertion steps (`"Assert that ..."` / `"Verify that ..."`). Likewise, when `DEF-20261021-1635` and `DEF-20261028-1246` changed `(timeout:50ms)` wall-clock enforcement and `assert_element_state` missing-element handling, `TimeoutIntegrationTest` was not updated to reflect the `StepTimeoutExceededException` wall-clock timeout contract.
- **Resolution:**
  1. Added `AgentToolLoopStep.isAssertionStepContext(...)` and updated `fail_step` handling and unresolved-assertion plain-text failure exits to throw `AssertionError` for assertion steps while keeping `ConclusiveFailureException` for non-assertion action steps and repeated `complete_step` bypass attempts.
  2. Preserved recoverable missing-element `ToolResult.error` handling in `BrowserToolProvider` (avoiding regression of `DEF-20261012-1122` / `DEF-20261028-1246`) and aligned `TimeoutIntegrationTest#testTimeoutFastFailureOnNonExistentElement` to accept `StepTimeoutExceededException` (verifying `timeoutSeconds == 1`) or `AssertionError` while rejecting `ConclusiveFailureException` and other unexpected exceptions.
- **Safety Net Added:**
  - `AgentToolLoopStepTest`: added 6 regression tests (`testFailStepOnAssertionStepAtRichThrowsAssertionErrorWithSanitizationAndScreenshot`, `testFailStepOnAssertionStepBelowRichAutoEscalatesOnceThenThrowsAssertionError`, `testFailStepAfterUnresolvedAssertionOnImplicitVerificationThrowsAssertionError`, `testPlainTextConclusionAfterUnresolvedAssertionThrowsAssertionError`, `testFailStepOnInteractiveCheckActionStillThrowsConclusiveFailureException`, and `testAssertionStepWithSubSecondTimeoutThrowsStepTimeoutExceededExceptionOnTurn2`).
  - Verified `AgentToolLoopStepTest` (113 tests), `BrowserToolProviderStabilityTest` (48 tests), `StateMachineRunnerTest` (8 tests), `FailFastAndNavigationGuardSandboxMockTest` (5 tests), and compilation of `neodymium-e2e-tests`.
  - Verified live integration tests with `-PLiveAPI`: `AssertIntegrationTest#testAssertVisibilityFailure[1,2]` (2/2), `AssertIntegrationTest#testAssertExistenceFailure[1,2]` (2/2), and `TimeoutIntegrationTest` (4/4: `testTimeoutFastFailureOnNonExistentElement[1]` + `testTimeoutPositivePassingStep[1,2,3]`) — 8/8 passed.
