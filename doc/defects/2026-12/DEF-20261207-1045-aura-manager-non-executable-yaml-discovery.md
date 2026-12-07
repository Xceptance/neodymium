# [DEF-20261207-1045] Aura Manager Discovers, Parses as Steps, and Schedules Non-Executable Data-Only YAML Files

- **Status:** `Resolved`
- **Opened:** 2026-12-07 10:45
- **Closed:** 2026-12-07 11:22
- **Component:** `neodymium-core` (`AuraFileService`, `AuraQueueService`, `YamlFileDto`), `aura-manager` (`AuraTestQueueController`, `AuraTestEditorController`, `AuraTestDashboardController`, `AuraPlaybookServiceImpl`, `AuraExecutionServiceImpl`, UI templates & scripts)
- **Scope:** `Aura Manager` / `Discovery & Execution`
- **Issue:** [GitLab #177](https://gitlab.xceptance.de/testautomation/test-automation-team-tasks/-/work_items/177)
- **Symptom:**
  When a project contains non-executable YAML files under `src/test/resources` (such as `@AiDataFile` data-only files with `data:`/`_data:` and no root `steps:` block, classic Neodymium dataset list files like `- testId: ...`, or empty/configuration-only YAML files), Aura Manager treated them identically to executable playbooks:
  1. Listed them in the `Tests (.yaml)` sidebar with selection checkboxes, included them in folder totals and bulk selection, and allowed queueing/executing them via `Run Queue`, `Run Open Test`, batch runs, and MCP `list_tests` / `run_test` / `run_suite`.
  2. Generated temporary `Aura_*_Test.java` sandbox runners at execution time that failed inside `YamlPlaybookParser` with `Playbook cannot be empty: ... parsed to 0 executable steps.`.
  3. Turned data keys into bogus visual editor steps in `AuraFileService.parsePlaybookSections(...)` due to an unguarded raw-line fallback and unconditional `parseSectionSteps(...)` on top-level dataset lists.
- **Root Cause:**
  1. `AuraFileService.getFileDetails(File)` only inspected `root.containsKey("steps")` via `String.valueOf(...)`, ignoring `_steps`, `before*`/`after*`, root `_include`/`include`, comment-only blocks, `_data`, and top-level YAML dataset lists, while fabricating `"Dataset 1"` for non-executable maps without `data:` and never surfacing executability metadata on `YamlFileDto`.
  2. `AuraFileService.getYamlFilesList()` also ran companion JSON playbook lookups (`findPlaybookFile`/`hasPlaybook`) regardless of whether a YAML file was executable.
  3. `AuraFileService.parsePlaybookSections(String)` executed `parseSectionSteps` on top-level dataset lists and fell back to raw text line parsing even when SnakeYAML had already parsed a structured `Map` or dataset `List`.
  4. Queue/editor controllers, templates, static JS, `AuraQueueService`, `AuraPlaybookServiceImpl`, and `AuraExecutionServiceImpl` only guarded on `hasError`, leaving valid non-executable YAML files selectable and runnable across all entry points.
- **Detection Gap ("What did we miss?"):**
  1. Existing unit tests in `AuraFileServiceTest`, `AuraQueueServiceTest`, `AuraTestQueueControllerTest`, `AuraPlaybookServiceTest`, and `AuraMcpToolServiceTest` tested malformed YAML (`hasError = true`) and valid playbooks, never valid YAML files containing zero executable steps (data-only maps, classic dataset lists, config-only, or comment-only files).
  2. `AuraManagerEditorUiTest#testPlaybooksQueuePageHasNoSaveAsBatchButtonAndProvidesRunTagging` queued a newly created 0-byte `.yaml` file immediately without adding any step, masking the lack of an executability requirement before queueing.
- **Resolution:**
  1. **Discovery & Parser (`neodymium-core`):** Extended `YamlFileDto` with `executable`, `totalSteps`, and `nonExecutableReason`. Updated `AuraFileService.getFileDetails(File)` to parse normalized YAML with SnakeYAML `SafeConstructor`, evaluate executable steps across `before`/`beforeEach`/`_beforeEach`/`_beforeAll`, `steps`/`_steps`, `after`/`afterEach`/`_afterEach`/`_afterAll`, and recursive cycle-guarded root `_include`/`include`, classify top-level YAML dataset lists safely without misclassifying natural-language step lines containing colons, avoid fabricating `"Dataset 1"` on non-executable maps lacking `data:`/`_data:`, and skip companion playbook detection when non-executable. Hardened `parsePlaybookSections(String)` so structured `Map` and classic dataset `List` documents never trigger raw-line fake steps and emit `"executable"` + `"nonExecutableReason"`.
  2. **Execution Guard (`neodymium-core` & `aura-manager`):** Injected `AuraFileService` into `AuraQueueService` to skip non-executable YAML and `.steps` files before `onRunStarted` / temporary runner generation; added executability filtering in `AuraPlaybookServiceImpl` (`listPlaybooks` excludes valid non-executable files from MCP `list_tests`) and validation in `AuraExecutionServiceImpl` (`dispatchRun`/`dispatchSuite`).
  3. **Queue, Editor & Dashboard UI (`aura-manager`):** Excluded non-executable YAML files from `AuraTestQueueController` selection checkboxes, folder totals/states, `toggleQueue`/`toggleAll`/`toggleFolder`, `startExecution`, `saveQueueAsBatch`, and `runBatch`. Rendered visible `Data`/`No steps` badges and read-only dataset rows in `test-selection.html`, omitted folder checkboxes on folders with zero runnable descendants in `dashboard-core.js`, defaulted non-empty data-only YAML files to `raw` editor mode with an informational banner (`#editorNonExecutableBanner`), and disabled `Run Open Test` (`#runCurrentTestBtn`) whenever a non-executable or `.steps` file is active.
- **Safety Net Added:**
  - `YamlFileDtoTest#testExecutableMetadataAndLegacyConstructorDefaults`
  - `AuraFileServiceTest#testGetFileDetailsAndListDistinguishExecutableVsNonExecutableYamlFiles`
  - `AuraFileServiceTest#testParsePlaybookSectionsDoesNotTurnDataOnlyYamlIntoSteps`
  - `AuraQueueServiceTest#testExecuteQueueSkipsAllNonExecutableFilesCleanlyWithoutStartingRun`
  - `AuraQueueServiceTest#testExecuteQueueMixedFiltersDataOnlyAndExecutesValidPlaybook`
  - `AuraPlaybookServiceTest#testListPlaybooksExcludesNonExecutableValidYamlAndKeepsErrors`, `#testGetNonExecutableReasonDelegatesSafely`
  - `AuraExecutionServiceTest#testDispatchRunRejectsNonExecutableYamlFile`, `#testDispatchSuiteRejectsNonExecutableYamlFile`
  - `AuraMcpToolServiceTest#testListTestsExcludesNonExecutableYamlFilesAndRunRejectsThem`
  - `AuraTestFileControllerTest#testRenderTestSelectionHidesCheckboxesAndShowsBadgesForNonExecutableYaml`
  - `AuraTestQueueControllerTest#testQueueSelectionAndFolderTotalsExcludeNonExecutableYamlFiles`, `#testExecutionAndBatchRefuseNonExecutableYamlFiles`, `#testQueueTemplateDisablesRunCurrentButtonWhenNonExecutable`
  - `AuraTestEditorControllerTest#testGetEditorFragmentWithDataOnlyYamlOpensRawWithNonExecutableMetadata`, `#testGetEditorFragmentWithEmptyNewYamlOpensVisualMode`
  - `AuraManagerEditorUiTest#testPlaybooksQueuePageHasNoSaveAsBatchButtonAndProvidesRunTagging` (updated to save a step before queueing)
  - Verified via:
    - `mvn -B test -pl neodymium-core -Dtest="YamlFileDtoTest,AuraFileServiceTest,AuraFileServiceDefectiveYamlTest,AuraQueueServiceTest"` (81 tests: `YamlFileDtoTest` 5, `AuraFileServiceTest` 49, `AuraFileServiceDefectiveYamlTest` 5, `AuraQueueServiceTest` 22; 0 failures, 0 errors, 0 skipped)
    - `mvn -B test -pl aura-manager -am -Dtest="AuraTestFileControllerTest,AuraTestQueueControllerTest,AuraTestDashboardControllerTest,AuraTestEditorControllerTest,AuraPlaybookServiceTest,AuraExecutionServiceTest,AuraMcpToolServiceTest,StaticResourceSyntaxTest" -DfailIfNoTests=false` (229 tests: `AuraMcpToolServiceTest` 12, `AuraTestEditorControllerTest` 31, `AuraTestDashboardControllerTest` 12, `AuraTestQueueControllerTest` 51, `AuraTestFileControllerTest` 13, `StaticResourceSyntaxTest` 89, `AuraExecutionServiceTest` 13, `AuraPlaybookServiceTest` 8; 0 failures, 0 errors, 0 skipped; compiles all 75 `aura-manager` test classes including `AuraManagerEditorUiTest`)
