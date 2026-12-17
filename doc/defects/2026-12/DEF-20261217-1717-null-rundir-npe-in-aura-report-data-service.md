# [DEF-20261217-1717] NullPointerException in `AuraReportDataService.hydrateMissingFailureSummaries` When `getRunDir` Returns `null`

- **Status:** `Resolved`
- **Opened:** 2026-12-17 15:34
- **Closed:** 2026-12-17 17:17
- **Component:** `aura-manager` (`AuraReportDataService`)
- **Scope:** `Aura Manager / Report Service`
- **Issue:** GitLab #249 (`https://gitlab.xceptance.de/testautomation/test-automation-team-tasks/-/work_items/249`)
- **Symptom:**
  Jenkins build #325 on `origin/develop` (`00a591ad6`) failed in `aura-manager` (`neodymium-manager`) with 9 `NullPointerException` errors (out of 1,227 tests): 8 of 44 tests in `TestBaseVariationHistoryTest` and 1 of 5 tests in `AuraReportRunRemovalTest`. Every failing test invoked `AuraReportDataService.getRunReport(...)` on a failed execution (`failed-unknown` or `failed-known`) whose `getDisplayFailureSummary()` was empty while `LocalRunJsonStorageService.getRunDir(...)` returned `null`.
- **Root Cause:**
  1. PR #640 (`ef99909b9`, `f2cfdccaf`) introduced `hydrateMissingFailureSummaries(...)` in `AuraReportDataService.getRunReport(...)` and passed `localRunJsonStorageService.getRunDir(effectiveRunId)` directly to `Files.exists(runDir)` without checking `localRunJsonStorageService != null` or `runDir != null`, violating the existing `runDir != null` guard convention used earlier in `getRunReport(...)`.
  2. Seven sibling `getRunDir(...)` call sites in `AuraReportDataService` (`getExecutionDetails`, both the playbook fallback and attachment resolution blocks of `buildExecutionDetailsDto`, `addBugToExecution`, `removeBugFromExecution`, `saveRunReportToDisk`, and `getRunTagsMap`, plus `localRunJsonStorageService.readRunJson(...)` in `getExecutionDetails`) similarly lacked `null` checks on `localRunJsonStorageService` and/or the returned `Path`, causing uncaught `NullPointerException`s or exception-driven control flow caught in broad `catch (Exception)` handlers.
- **Detection Gap ("What did we miss?"):**
  PR #640's verification (`AuraReportViewControllerSpringContextTest`, `TestExecutionDtoTest`) exercised `hydrateMissingFailureSummaries(...)` only against a Spring-wired `LocalRunJsonStorageService` backed by a real directory where `getRunDir(...)` never returns `null`. Targeted pre-merge test runs omitted Mockito-based `AuraReportDataService` unit tests (`TestBaseVariationHistoryTest`, `AuraReportRunRemovalTest`) that stub `readRunJson(...)` while leaving `getRunDir(...)` unstubbed.
- **Resolution:**
  1. Added `private Path resolveRunDir(final String runId)` in `AuraReportDataService` to return `null` whenever `localRunJsonStorageService` or `runId` is `null`, or when `getRunDir(runId)` returns `null`.
  2. Guarded `hydrateMissingFailureSummaries(...)`, `getExecutionDetails(...)` (both `runDir` and `readRunJson`), `buildExecutionDetailsDto(...)` (both playbook fallback and attachment resolution), `addBugToExecution(...)`, `removeBugFromExecution(...)`, `saveRunReportToDisk(...)`, and `getRunTagsMap(...)` consistently against `null` `runDir` / `localRunJsonStorageService`.
- **Safety Net Added:**
  - `aura-manager`: `AuraReportNullRunDirResilienceTest.testGetRunReportWithFailedExecutionsMissingSummaryHandlesNullRunDir` verifies `getRunReport(...)` with `failed-unknown` and `failed-known` executions missing inline failure summaries when `getRunDir(...)` returns `null`.
  - `aura-manager`: `AuraReportNullRunDirResilienceTest.testGetExecutionDetailsHandlesNullRunDirAndNullStorageService` verifies `run.json` fallback when `getRunDir(...)` returns `null` and clean `null` return when `localRunJsonStorageService` is `null`.
  - `aura-manager`: `AuraReportNullRunDirResilienceTest.testBuildExecutionDetailsDtoHandlesNullRunDirOnPlaybookAndAttachmentResolution` verifies `buildExecutionDetailsDto(...)` skips playbook and attachment lookups without throwing when `getRunDir(...)` returns `null`.
  - `aura-manager`: `AuraReportNullRunDirResilienceTest.testAddAndRemoveBugToExecutionHandleNullRunDir` verifies bug link/unlink updates return the updated execution DTO without throwing when `getRunDir(...)` returns `null`.
  - `aura-manager`: `AuraReportNullRunDirResilienceTest.testSaveRunReportToDiskAndGetRunTagsMapHandleNullRunDir` verifies `saveRunReportToDisk(...)` exits cleanly and `getRunTagsMap(...)` preserves repository tags when `getRunDir(...)` or `localRunJsonStorageService` is `null`.
  - Regression verification across `TestBaseVariationHistoryTest` (44 tests), `AuraReportRunRemovalTest` (5 tests), and the full `aura-manager` test suite.
