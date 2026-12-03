# [DEF-20261203-1157] AiSession Overwrites `recordedStatus` and Drops `recordedFailureReason` When Merging Inline Playbook Steps

- **Status:** `Resolved`
- **Opened:** 2026-12-03 11:34
- **Closed:** 2026-12-03 11:57
- **Component:** `neodymium-core` (`AiSession`, `YamlPlaybookParser`)
- **Scope:** `Core Engine`
- **Issue:** [GitLab #192](https://gitlab.xceptance.de/testautomation/test-automation-team-tasks/-/issues/192), Jenkins Build `#317` (`OptionalIntegrationTest#testOptionalFailingStepBypassed[3]`)
- **Symptom:**
  In Jenkins Build `#317`, `org.neodymium.ai.integration.live.OptionalIntegrationTest#testOptionalFailingStepBypassed[3]` (`REPLAY_WITH_HEALING`) failed `hasNoLlmCalls()` (`expected: <0> but was: <2>`). After PR `#593` ([GitLab #189](https://gitlab.xceptance.de/testautomation/test-automation-team-tasks/-/issues/189)) correctly caused step `#2` (`Click the optional button #non-existent-button (optional)`) to soft-fail via `fail_step` and record `status=FAILED`, `toolCalls=[]` in `FORCE_RECORDING`, `REPLAY_STRICT` emitted `"No recorded tool calls found for step..."` (only passing because `(optional)` caught that error too), while `REPLAY_WITH_HEALING` treated the step as unrecorded (`hasRecordedContent == false` -> `isReplay == false`) and launched `AgentToolLoopStep` against Gemini.
- **Root Cause:**
  1. `YamlPlaybookParser.resetExecutionState(...)` moves `status` -> `recordedStatus` (`FAILED`) and `failureReason` -> `recordedFailureReason`, then resets `status = PENDING`, `failed = false`, and `failureReason = null`.
  2. During inline-YAML step merging in `AiSession.execute(Playbook, SessionData)`, lines `607-617` set `parsed.setRecordedStatus(recorded.getStatus())` (`PENDING`) and only copied `recordedFailureReason` when `recorded.getFailureReason()` was non-null (`null`), ignoring `recorded.getRecordedStatus()` and `recorded.getRecordedFailureReason()`. That overwrote `parsed.recordedStatus` with `PENDING` and dropped `recordedFailureReason`.
  3. Because `ExecuteActionsStep` checks `step.getRecordedStatus() != null && step.getRecordedStatus() != PlaybookStepStatus.PENDING` in `hasRecordedContent`, `isRecordedCompletedStep`, and `effectiveStatus`, 0-action post-reset steps (`FAILED` or `SUCCESS`) appeared unrecorded in programmatic inline-YAML replay. In addition, persisting `"recordedStatus": "PENDING"` could block `YamlPlaybookParser.resetExecutionState` from preserving terminal `status` on subsequent parses.
- **Detection Gap ("What did we miss?"):**
  1. `AiSessionTest#testExecutePreservesStatusOfRecordedZeroActionSteps` manually constructed a `PlaybookStep` with `setStatus(PlaybookStepStatus.SUCCESS)` without passing it through `YamlPlaybookParser.resetExecutionState`, so `recorded.getStatus()` was non-`PENDING` and masked the bug.
  2. `mock/OptionalIntegrationTest` ran only `FORCE_RECORDING` and `REPLAY_STRICT` (not `REPLAY_WITH_HEALING`), queued a hardcoded `CLICK` action rather than a 0-action `fail_step`, and did not assert `hasNoLlmCalls()` or the preserved failure reason.
- **Resolution:**
  1. Updated `AiSession.execute(Playbook, SessionData)` to compute `effectiveRecordedStatus` preferring `recorded.getRecordedStatus()` when non-null and `!= PlaybookStepStatus.PENDING`, falling back to `recorded.getStatus()` when non-null and `!= PlaybookStepStatus.PENDING` (never writing `PENDING` into `parsed.recordedStatus`), and to compute `effectiveRecordedFailureReason` preferring non-blank `recorded.getRecordedFailureReason()` over non-blank `recorded.getFailureReason()`.
  2. Hardened `YamlPlaybookParser.resetExecutionState(...)` so stale `recordedStatus == PlaybookStepStatus.PENDING` or blank `recordedFailureReason` does not block preserving terminal `status` / `failureReason`.
- **Safety Net Added:**
  - `AiSessionTest#testExecuteInReplayWithHealingReplaysPostResetFailedOptionalZeroActionStepWithZeroLlmCalls`
  - `AiSessionTest#testExecuteInReplayStrictReplaysPostResetFailedZeroActionStepWithRecordedReason`
  - `AiSessionTest#testExecutePreservesPostResetSuccessStatusOfZeroActionStepInStrictAndHealingReplay`
  - `AiSessionTest#testExecuteDoesNotPolluteRecordedStatusWithPendingAndFallsBackFromStalePending`
  - `YamlPlaybookParserTest#testJsonRecordedStepsOverwriteStalePendingRecordedStatusOnReset`
  - Verified via:
    - `mvn -B test -pl neodymium-core -Dtest="org.neodymium.ai.session.AiSessionTest,org.neodymium.ai.playbook.YamlPlaybookParserTest,org.neodymium.ai.pipeline.steps.ExecuteActionsStepTest"` (135 tests, 0 failures, 0 errors, 0 skipped prior to unused-import cleanup in `AiSessionTest`)
    - `mvn -B test -pl neodymium-core -Dtest="org.neodymium.ai.session.AiSessionTest,org.neodymium.ai.playbook.YamlPlaybookParserTest"` (90 tests, 0 failures, 0 errors, 0 skipped after unused-import cleanup)
    - `mvn -B test -pl neodymium-e2e-tests -am -Dtest="org.neodymium.ai.integration.mock.OptionalIntegrationTest" -DfailIfNoTests=false` (2 tests, 0 failures, 0 errors, 0 skipped)
    - `mvn -B test -pl neodymium-e2e-tests -am -De2e.excludedGroups= -Dtest="org.neodymium.ai.integration.live.OptionalIntegrationTest" -DfailIfNoTests=false` (6 tests, 0 failures, 0 errors, 0 skipped; `[2]` `REPLAY_STRICT` and `[3]` `REPLAY_WITH_HEALING` replayed the recorded `fail_step` reason in 0 LLM calls)
