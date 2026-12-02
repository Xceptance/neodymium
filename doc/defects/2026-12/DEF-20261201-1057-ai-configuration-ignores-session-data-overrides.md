# [DEF-20261201-1057] AiConfiguration Ignores SessionData Dynamic Overrides Causing Unwanted Visual RCA Calls

- **Status:** `Resolved`
- **Opened:** 2026-12-01 10:36
- **Closed:** 2026-12-01 10:57
- **Component:** `neodymium-core` (`AiConfiguration`, `SessionData`, `StateMachineRunner`, `VisualRcaStep`)
- **Scope:** `Core Engine` & `Configuration`
- **Issue:** GitLab `#184`
- **Symptom:**
  Calling `session.data().putDynamic("neodymium.ai.visualRca.enabled", false, false)` (for example in `TimeoutIntegrationTest#testTimeoutFastFailureOnNonExistentElement`, observed in Jenkins builds #304 and #310) was silently ignored. After the step failed, Visual RCA still executed (`Visual RCA analysis: ...`), adding ~14–18 s of unwanted latency and LLM calls. Other per-session `neodymium.ai.*` overrides stored via `session.data().putDynamic(...)` (such as `neodymium.ai.step.maxTokens` or `neodymium.ai.ssim.minScore`) were similarly ignored by `AiConfiguration`.
- **Root Cause:**
  1. `AiConfiguration.getProperty(...)` resolved configuration values only from `Neodymium.getData()`, `System.getProperty()`, and loaded property files / environment variables, never consulting `ExecutionContext.getActiveContext().getSessionData()`. Special-cased tier getters `AiConfiguration.getVisualSsimMinScore()` and `AiConfiguration.isCommunicationLogEnabled()` likewise bypassed `SessionData`.
  2. `AiConfiguration.getAllProperties()` and `AiConfiguration.resolvePlaceholders(...)` did not account for active `SessionData` dynamic overrides or `DataEntry.sensitive()` masking flags when active session data was present.
  3. `StateMachineRunner.runVisualRca(context, exception)` checked `AiConfiguration.getInstance().isVisualRcaEnabled()` before binding `ExecutionContext.setActiveContext(context)`, risking evaluation against a stale or wrong thread-local context if a failing step modified the active context.
  4. `SessionData` only exposed `getEntry(key)` / `get(key)`, which fall back to `Neodymium.configuration()`, making direct invocation from `AiConfiguration` unsafe due to precedence inversion (`neodymium.properties` shadowing `ai.properties` / env vars) and recursion risk.
- **Detection Gap ("What did we miss?"):**
  Existing Visual RCA configuration tests (`AiConfigurationTest`, `VisualRcaStepTest`, `RunnerIntegrationTest`, and `neodymium-e2e-tests` suites) configured `neodymium.ai.visualRca.enabled` via `System.setProperty(...)` or `Neodymium.getData().put(...)` rather than `session.data().putDynamic(...)`. No unit test in `AiConfigurationTest`, `VisualRcaStepTest`, or `StateMachineRunnerTest` asserted per-session `SessionData` dynamic overrides or precedence relative to `Neodymium.getData()` and `System.getProperty()`.
- **Resolution:**
  1. Added pure, zero-fallback layer accessors `getDynamicEntry(key)`, `getStaticEntry(key)`, `getDynamicEntries()`, and `getStaticEntries()` to `SessionData` (reusing a shared `findEntryInLayer(...)` helper).
  2. Updated `AiConfiguration` (`getProperty`, `getVisualSsimMinScore`, `isCommunicationLogEnabled`, `resolvePlaceholders`, and `getAllProperties`) to consult active `ExecutionContext` `SessionData` overrides in strict precedence (`SessionData` dynamic > `Neodymium.getData()` > `SessionData` static > `System` properties > config files / env vars > default) with a `ThreadLocal` re-entrancy guard (`RESOLVING_SESSION_DATA`) and preserving `DataEntry.sensitive()` masking as `[SENSITIVE_VALUE]` while preventing sensitive session entries from expanding via placeholder substitution.
  3. Updated `StateMachineRunner.runVisualRca(context, exception)` to bind `ExecutionContext.setActiveContext(context)` (and restore in `finally`) before calling `AiConfiguration.getInstance().isVisualRcaEnabled()`.
- **Safety Net Added:**
  - `SessionDataTest#testGetDynamicEntryResolvesDynamicLayerOnlyWithoutFallbacks`
  - `SessionDataTest#testGetStaticEntryResolvesStaticLayerOnlyWithoutFallbacks`
  - `AiConfigurationTest#testSessionDataDynamicOverridesPrecedenceAndContextIsolation`
  - `AiConfigurationTest#testFullSessionDataPrecedenceLadderAndNullFallthrough`
  - `AiConfigurationTest#testVisualSsimMinScoreAndCommunicationLogHonorSessionData`
  - `AiConfigurationTest#testSessionDataSensitivityMaskingAndPlaceholderSafety`
  - `AiConfigurationTest#testSessionDataRecursionGuardTerminatesCleanly`
  - `VisualRcaStepTest#testVisualRcaSkippedWhenDisabledViaSessionDataDynamicOverride`
  - `VisualRcaStepTest#testVisualRcaEnabledViaSessionDataDynamicOverrideWhenSystemPropertyFalse`
  - `StateMachineRunnerTest#testStateMachineRunnerSkipsVisualRcaWhenDisabledViaSessionDataDynamicOverride`
