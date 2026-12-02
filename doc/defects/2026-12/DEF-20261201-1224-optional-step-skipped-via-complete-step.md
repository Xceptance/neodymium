# [DEF-20261201-1224] Optional Action Step Skipped via `complete_step` Instead of Triggering `fail_step` Soft Failure

- **Status:** `Resolved`
- **Opened:** 2026-12-01 11:39
- **Closed:** 2026-12-01 12:24
- **Component:** `neodymium-core` (`AgentToolLoopStep`)
- **Scope:** `Core Engine` & `Prompt/AI`
- **Issue:** [GitLab #189](https://gitlab.xceptance.de/testautomation/test-automation-team-tasks/-/issues/189), Jenkins Build `#310` (`A1 — OptionalIntegrationTest#testOptionalFailingStepBypassed`)
- **Symptom:**
  In `org.neodymium.ai.integration.live.OptionalIntegrationTest#testOptionalFailingStepBypassed` (step instruction: `Click the optional button #non-existent-button (optional)`), after `YamlPlaybookParser` stripped the `(optional)` tag, the LLM still saw `"optional button"` in the natural-language instruction. After calling `query_dom` and finding 0 matching elements, the LLM invoked `complete_step` with a summary indicating it was skipping the missing button instead of calling `fail_step`. `AgentToolLoopStep` accepted `complete_step`, marking the step `SUCCESS` instead of throwing `ConclusiveFailureException`, so `StateMachineRunner`'s `if (playbookStep != null && playbookStep.isOptional())` handler never ran and `hasSoftFailedStepCount(1)` failed (`softFailedStepCount == 0`, also cascading into a `REPLAY_STRICT` failure). Any real user writing prose containing `"optional"` alongside `(optional)` hit the same failure mode.
- **Root Cause:**
  1. `AgentToolLoopStep`'s **Rule 3 (`ACTION STEPS`)** only warned the model not to call `complete_step` *"If an action fails..."* and did not explicitly address missing targets discovered via read-only `query_dom` (0 matches), nor clarify that prose calling an element "optional" must still use `fail_step` so the runner records `(optional)` soft failures rather than borrowing Rule 6's conditional skip behavior.
  2. `AgentToolLoopStep` only blocked `complete_step` on interactive instructions when `hasActionToolFailed == true`. Because read-only `query_dom` is classified as a discovery tool (`isDiscoveryTool`), it added zero entries to `executedActions` and left `hasActionToolFailed == false`, allowing both direct `complete_step` calls and co-proposed `[query_dom, complete_step]` calls to finish the loop as `SUCCESS`.
  3. Simply rejecting all 0-action `complete_step` calls unconditionally or parsing English conditional keywords (`"if"` / `"when"`) in Java would either break genuine conditional steps combined with `(optional)` (e.g. `Close the VIP Privilige Wheel dialog when open (optional).`) or violate Neodymium's language-neutrality requirement.
- **Detection Gap ("What did we miss?"):**
  Existing unit tests in `AgentToolLoopStepTest` tested milestone confirmation (`testMilestonePrematureCompletionChallengedAndConfirmed`), unresolved assertions, and `fail_step` auto-escalation, but had no unit test where an `(optional)` step invoked only `query_dom` (0 executed non-discovery actions) and then attempted `complete_step` or `[query_dom, complete_step]`. Meanwhile, `mock/OptionalIntegrationTest` used a hardcoded mock `CLICK` response on `#non-existent-button`, masking live LLM `query_dom -> complete_step` behavior until live execution in Jenkins.
- **Resolution:**
  1. Clarified **Rule 3 (`ACTION STEPS`)** in `AgentToolLoopStep.java` so that missing targets—including when `query_dom` returns `0` matches—must invoke `fail_step` rather than `complete_step`, even if the wording calls the target optional (reserving 0-action `complete_step` skips strictly for explicit conditional clauses under Rule 6).
  2. Computed `isOptional` in `AgentToolLoopStep.executeLoop(...)` (from `step.isOptional()` and raw/resolved instruction `(optional)` tag fallback) and introduced a dedicated 1-turn feedback challenge flag (`hasChallengedEmptyOptionalCompleteStep`) whenever `isOptional && !isVisual && executedActions.isEmpty()`:
     - Rejects the first `complete_step` with direct feedback instructing the LLM to call `fail_step` if the target is missing (and only invoke `complete_step` again if an explicit conditional evaluated to false), while enforcing the token budget grace check.
     - Defers the co-proposed `complete_step` shortcut (`blockEmptyOptionalCoProposed`) when `executedActions.isEmpty()` on non-visual `(optional)` steps so `[query_dom, complete_step]` cannot bypass the feedback guard on Turn 1.
     - Leaves non-optional conditional steps (`!isOptional`) and visual optional steps (`isVisual`) untouched with zero extra LLM turns.
  3. Preserved `"Click the optional button #non-existent-button (optional)"` in `live/OptionalIntegrationTest` as a live regression guard for real-user phrasing.
- **Safety Net Added:**
  - `AgentToolLoopStepTest#testOptionalStepZeroActionCompleteStepChallengedThenFailStep`
  - `AgentToolLoopStepTest#testOptionalStepZeroActionCompleteStepConfirmedForConditionalSkip`
  - `AgentToolLoopStepTest#testOptionalStepCoProposedQueryDomAndCompleteStepDeferredAndChallenged`
  - `AgentToolLoopStepTest#testOptionalVisualStepZeroActionCompleteStepAllowedImmediately`
  - `AgentToolLoopStepTest#testNonOptionalStepZeroActionCompleteStepNotChallenged`
  - `AgentToolLoopStepTest#testOptionalStepWithExecutedActionCompletesWithoutChallenge`
  - `AgentToolLoopStepTest#testOptionalCompoundStepWithMilestonesZeroActionCompleteStepConfirmedWithoutThrashing`
  - Verified via targeted AI unit tests (`mvn -B test -pl neodymium-core -Dtest="org.neodymium.ai.pipeline.**.*Test,org.neodymium.ai.runner.**.*Test,org.neodymium.ai.model.PlaybookStepTest"`, 256 tests, 0 failures, 0 errors) and `mvn -B test -pl neodymium-e2e-tests -Dtest="org.neodymium.ai.integration.mock.OptionalIntegrationTest"` (2 tests, 0 failures, 0 errors).
