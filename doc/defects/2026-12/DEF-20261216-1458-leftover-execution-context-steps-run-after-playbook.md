# [DEF-20261216-1458] Leftover `ExecutionContext` Steps and `TryCatchStep` Scopes Execute After `after:` Teardown on Failure

- **Status:** `Resolved`
- **Opened:** 2026-12-16 10:07
- **Closed:** 2026-12-16 14:58
- **Component:** `neodymium-core` (`ExecutionContext`, `StateMachineRunner`, `NeodymiumAiRunner`, `AiSession`)
- **Scope:** `Core / Playbook Lifecycle & State Machine`
- **Issue:** GitLab #239 (`https://gitlab.xceptance.de/testautomation/test-automation-team-tasks/-/work_items/239`)
- **Symptom:**
  When a YAML playbook test with an `after:` block failed during `before:` or `steps:`, the `after:` teardown steps executed first and `StateMachineRunner.run()` then continued popping and executing leftover internal sub-steps (such as `verifyStep` and `endHookStep`) and remaining unexecuted `before:`/`steps:` entries against the torn-down state. This produced a second broken/failed step, duplicate `StepFinishedEvent` dispatches, extra LLM/token usage, and a second Visual RCA call that overwrote the primary failure's Visual RCA diagnosis in the report (observed in `AddChildTest`, `EditBasicDataTest`, `EditAddressTest`, and `RegisteredWishlistFromPLPTest` on `neodymium-core` `6.0.0-BETA-2-SNAPSHOT`).
- **Root Cause:**
  1. `StateMachineRunner.run()`'s `finally` block marked the current step `FAILED` and invoked `markRemainingStepsAsSkipped(context, currentStepObj)` on `!success && failureCause != null`, but never called `context.clearSteps()` and left per-step scratch entries in `ExecutionContext.transientData` (`KEY_PRE_CLICK_COORD_TILE_MATRIX`, `KEY_PRE_HEALING_TARGETS`, `KEY_POST_ACTION_STATE`, `KEY_PRE_ACTION_STATE`, `AgentToolLoopStep.KEY_TOOL_LOOP_SUMMARY`, `KEY_IS_FULL_PAGE_SCREENSHOT`).
  2. `NeodymiumAiRunner.runAfterPlaybook()` / `runPlaybookForMethod()` (`@AfterEach`) and `AiSession.execute(Playbook)` pushed `after:` steps onto the shared `ExecutionContext` without clearing leftover pending steps first.
  3. `ExecutionContext.clearSteps()` cleared only `runStack` without clearing `tryCatchStack`, leaving orphaned `TryCatchStep` scopes whose `EndTryStep` markers had been discarded; any matching exception in `after:` could invoke the aborted step's stale handler and drain subsequent `after:` steps.
- **Detection Gap ("What did we miss?"):**
  Existing lifecycle tests in `PlaybookLifecycleExecutionTest` only covered single-step `before:`/`steps:` blocks, so no subsequent `before:`/`steps:` entries remained on `ExecutionContext.runStack` after failure; furthermore, tests did not assert `ExecutionContext.hasSteps() == false`, `ExecutionContext.peekTryCatch() == null`, single `StepFinishedEvent` dispatch, or single Visual RCA invocation.
- **Resolution:**
  1. Updated `ExecutionContext.clearSteps()` to clear both `this.runStack` and `this.tryCatchStack`, preserving the 1:1 stack invariant across all callers.
  2. Wrapped failure finalization in `StateMachineRunner.run()`'s `finally` block (`if (!success && failureCause != null)`) in `try { ... } finally { context.clearSteps(); clearStepScratchTransientData(context); }` so leftover steps, active `TryCatchStep` scopes, and per-step scratch keys are always cleared on failure while retaining failure diagnostics (`KEY_LAST_EXECUTION_ERROR`, `KEY_CURRENT_STEP_ACTIONS`, `KEY_VISUAL_RCA_*`, `KEY_CURRENT_PLAYBOOK_STEP`).
  3. Added defensive `clearSteps()` calls prior to scheduling teardown steps in `NeodymiumAiRunner.runAfterPlaybook()`, `NeodymiumAiRunner.runPlaybookForMethod()` (`@AfterEach`), and `AiSession.execute(Playbook)`.
- **Safety Net Added:**
  - `neodymium-core`: `PlaybookLifecycleExecutionTest.testMultiStepBeforeFailureClearsRemainingStepsBeforeAfterBlock` verifies multi-step `before:` failure leaves `before_2` and `core_1` `NOT_RUN`, executes only `after_1`, and leaves both stacks empty.
  - `neodymium-core`: `PlaybookLifecycleExecutionTest.testMultiStepCoreFailureRunsAfterOnlyAndPreservesPrimaryVisualRca` verifies multi-step `steps:` failure with Visual RCA enabled executes only `after_1`, dispatches `StepFinishedEvent` once for `core1`, runs Visual RCA once, and preserves the primary diagnosis in both `ExecutionContext` and `TestExecutionReport`.
  - `neodymium-core`: `StateMachineRunnerTest.testStateMachineRunnerClearsRemainingStepsTryCatchAndScratchStateOnFailure` verifies direct `StateMachineRunner.run()` failure clears `runStack`, `tryCatchStack`, and all 6 per-step scratch keys, preventing stale handlers or leftover steps from running on a subsequent `StateMachineRunner.run()`.
  - `neodymium-core`: `NeodymiumAiRunnerTest.testRunAfterPlaybookClearsLeftoverExecutionContextSteps` verifies `NeodymiumAiRunner` lifecycle failure clears leftover steps before executing `after:` teardown.
