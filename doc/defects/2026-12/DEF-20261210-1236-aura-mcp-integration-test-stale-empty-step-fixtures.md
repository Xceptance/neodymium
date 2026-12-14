# [DEF-20261210-1236] Stale Empty-Step YAML Fixtures in `AuraMcpIntegrationTest` Failing After `gl-177` Executability Guard

- **Status:** `Resolved`
- **Opened:** 2026-12-07 11:36
- **Closed:** 2026-12-10 12:36
- **Component:** `aura-manager` (`AuraMcpIntegrationTest`)
- **Scope:** `Test Harness & Fixtures` / `MCP Execution Integration`
- **Issue:** Follow-up to [GitLab #177](https://gitlab.xceptance.de/testautomation/test-automation-team-tasks/-/work_items/177) (PR `#607`, commit `d723cd8e5`)
- **Symptom:**
  Three execution tests in `AuraMcpIntegrationTest` failed against `develop`:
  1. `testToolRunTestIndependently` (`AuraMcpIntegrationTest.java:221`): `Status must be RUNNING or ENQUEUED ==> expected: <true> but was: <false>`.
  2. `testToolRunSuiteIndependently` (`AuraMcpIntegrationTest.java:244`): `Suite status must be RUNNING or ENQUEUED ==> expected: <true> but was: <false>`.
  3. `testCancelRunPurgesPendingQueue` (`AuraMcpIntegrationTest.java:469`): `expected: <CONFIRMATION_REQUIRED> but was: <ERROR>`.
- **Root Cause:**
  1. Commit `d723cd8e5` (`gl-177`) added executability checks in `AuraExecutionServiceImpl#dispatchRun` and `#dispatchSuite` delegating to `AuraFileService#getNonExecutableReason`, rejecting valid YAML files with 0 executable steps (`steps: []`) prior to queuing.
  2. Those three integration tests still seeded `steps: []` test fixtures, causing `runTest` and `runSuite` to return `status = "ERROR"` with `runId = null`.
  3. In `testCancelRunPurgesPendingQueue`, neither `toolService.runTest(...)` launch result was asserted before invoking `toolService.cancelRun(runId2, null)`, causing `cancelRun(null, null)` to hit `runId` blank validation and mask the launch failure as an unexpected `ERROR` instead of `CONFIRMATION_REQUIRED`.
- **Detection Gap ("What did we miss?"):**
  The `-Punit-tests` Maven profile in `aura-manager/pom.xml` excludes `**/*IntegrationTest.java`. Verification for `gl-177` ran unit tests (`AuraMcpToolServiceTest`, `AuraExecutionServiceTest`) and UI tests without executing `AuraMcpIntegrationTest` (matching the same detection gap previously seen in GitLab `#175`).
- **Resolution:**
  1. Updated `testToolRunTestIndependently`, `testToolRunSuiteIndependently`, and `testCancelRunPurgesPendingQueue` in `AuraMcpIntegrationTest` to create executable playbook fixtures containing `- open: https://example.org` via a shared `executablePlaybook(final String name)` helper (consistent with `testFullLifecycleFlow`).
  2. Added explicit launch status (`RUNNING` or `ENQUEUED`) and non-null `runId` assertions for both `run1` and `run2` in `testCancelRunPurgesPendingQueue`.
  3. Autowired `AuraExecutionService` and tracked dispatched `runId`s across execution tests so `@AfterEach` cancels any lingering runs via `executionService.cancelRun(runId)` before deleting test fixtures.
- **Safety Net Added:**
  - `aura-manager`: Updated `AuraMcpIntegrationTest#testToolRunTestIndependently`, `#testToolRunSuiteIndependently`, and `#testCancelRunPurgesPendingQueue` with valid executable fixtures and launch assertions.
  - `aura-manager`: Added `AuraMcpIntegrationTest#testToolRunTestAndRunSuiteRejectNonExecutablePlaybooks` to lock down `gl-177`'s non-executable `steps: []` rejection contract (`ERROR`, `runId == null`, message containing `"non-executable"`) at the Spring integration layer.
