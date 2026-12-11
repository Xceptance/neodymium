# [DEF-20261211-1453] NoSuchFrameException and NoSuchWindowException Aborted Agent Runs via Stop Criterion 6

- **Status:** `Resolved`
- **Opened:** 2026-12-11 14:40
- **Closed:** 2026-12-11 14:53
- **Component:** `neodymium-core` (`AgentToolLoopStep`, `FrameContextManager`)
- **Scope:** `Framework` (`Agent Tool Loop / Frame Context Switching`)
- **Issue:** GitLab #221 (`testautomation/test-automation-team-tasks`)
- **Symptom:**
  When the LLM emitted an invalid or non-iframe `frameSelector` (e.g., targeting a wrapper `<span>` or `<div>` instead of an actual `<iframe>`), `FrameContextManager.enter(...)` threw `org.openqa.selenium.NoSuchFrameException`. In `AgentToolLoopStep`, this immediately aborted the entire test run with **Stop Criterion 6 (`Fatal environment failure`)** via `ConclusiveFailureException`, preventing the agent from self-correcting or escalating context depth.
- **Root Cause:**
  1. `AgentToolLoopStep` only caught `JavascriptException | InvalidSelectorException | InvalidElementStateException` as recoverable WebDriver tool errors. Because `NoSuchFrameException` and `NoSuchWindowException` extend `NotFoundException` -> `WebDriverException`, they fell through to `catch (final WebDriverException e)` and triggered Stop Criterion 6.
  2. `FrameContextManager.enter(...)` caught `final Exception e` and unconditionally wrapped all failures — including `NoSuchSessionException`, `SessionNotCreatedException`, `NoSuchWindowException`, and `UnhandledAlertException` — into `NoSuchFrameException`, which would mask genuinely dead browser sessions or produce misleading iframe hints once `NoSuchFrameException` became recoverable.
- **Detection Gap ("What did we miss?"):**
  `AgentToolLoopStepTest` verified that generic `WebDriverException` triggered Stop Criterion 6, but lacked unit tests verifying recoverable handling and context escalation for `NoSuchFrameException` / `NoSuchWindowException`, fatal-session cause propagation through `NoSuchFrameException`, and non-frame exception propagation out of `FrameContextManager.enter(...)`.
- **Resolution:**
  1. Updated `FrameContextManager.enter(...)` to wrap only expected frame/locator/syntax failures (`NoSuchFrameException`, `NoSuchElementException`, `StaleElementReferenceException`, `InvalidSelectorException`, `InvalidElementStateException`, `JavascriptException`, `IllegalArgumentException`) in `NoSuchFrameException` (with `restoreContext`), while letting all other `WebDriverException`s (dead sessions, crashed/unreachable browsers, closed windows, unhandled alerts) propagate directly after clearing `ACTIVE_FRAME_PATH`.
  2. Added a dedicated `catch (final NoSuchFrameException | NoSuchWindowException e)` block before `catch (final WebDriverException e)` in `AgentToolLoopStep`:
     - Triggers Stop Criterion 6 if `hasFatalSessionCause(e)` detects `NoSuchSessionException` or `SessionNotCreatedException` in the cause chain.
     - For `NoSuchWindowException`, when a live WebDriver is active, runs `recoverOpenWindow(driver)` to switch to the first remaining open window (resetting tracked frame path and hover state, tolerating `UnhandledAlertException` on `defaultContent()` while failing fast on dead sessions or advancing past concurrently closed handles), or triggers Stop Criterion 6 if no open windows remain; otherwise returns `ToolResult.error(...)` with a window/tab hint.
     - For `NoSuchFrameException`, returns `ToolResult.error(...)` with an actionable hint to target `<iframe>`/`<frame>` elements directly (or omit `frameSelector` for the main document).
     - Escalates `activeContextLevel` and updates `ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL` in both recoverable cases.
- **Safety Net Added:**
  - Targeted verification: `mvn test -pl neodymium-core -Dtest=AgentToolLoopStepTest,FrameContextManagerScopeTest` (`Tests run: 157, Failures: 0, Errors: 0, Skipped: 0`).
  - `FrameContextManagerScopeTest` (16): added `testEnterPropagatesNonFrameWebDriverExceptionsDirectly`.
  - `AgentToolLoopStepTest` (141): added `testNoSuchFrameExceptionIsRecoverableAndEscalatesContextLevel`, `testNoSuchWindowExceptionIsRecoverableAndEscalatesContextLevel`, `testNoSuchFrameExceptionWithFatalSessionCauseTriggersStopCriterion6`, and `testRecoverOpenWindowHandlesEmptyDeadSessionAndFallbackRace`.
