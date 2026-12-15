# [DEF-20261215-1355] PR #630 Third-Pass Hardening: Key-Colliding `${var}` Protection, Synthetic Compound Parent Exclusion, Runtime Secret Scoping, and Nested Tool Sanitization

- **Status:** `Resolved`
- **Opened:** 2026-12-15 13:45
- **Closed:** 2026-12-15 14:05
- **Component:** `neodymium-core` (`LlmSanitizerHelper`, `DefaultContextSanitizer`, `SanitizationContext`, `DefaultActionSanitizer`, `AgentToolLoopStep`, `AiSession`)
- **Scope:** `Framework` (`AI/Security`, `AI/Sanitization`, `AI/Prompting`, `AI/Record-Replay`)
- **Issue:** [GitHub #487](https://github.com/Xceptance/neodymium/issues/487) / PR #630 (`f9ee98cd5` review audit)
- **Symptom:**
  Ground-truth inspection of PR #630 (`f9ee98cd5`) surfaced five remaining correctness and security edge cases:
  1. When a sensitive variable's value matched a variable key segment (e.g., `user.password = "password"` or `demo.token = "token"`), `LlmSanitizerHelper.maskSensitiveValues` corrupted unexpanded `${user.password}` / `${api.token}` placeholders in prompts, logs, and multi-turn assistant `toolCalls` into `${user.[MASKED_VAR_user.password]}` (unmasking to `${user.${user.password}}`) or `${api.[REDACTED]}` (triggering a `ToolCallPlaceholderGuard` retry loop).
  2. Compound `->-` steps carrying `YamlPlaybookParser`'s synthetic `"Substeps begining with <firstSubstep>"` parent title leaked sub-step 0's `${var}` placeholders into sibling sub-steps and doubled `occurrenceBudget` on `parentStep` and `subSteps[0]`.
  3. Sensitive runtime/stored variables (`putStored` / `putRuntime(..., true)`) became globally reversible (`[MASKED_VAR_key]`) inside untrusted DOM snapshots on all subsequent unrelated steps, while short/trivial Tier 3 unreferenced secrets (e.g., 4-digit PIN `"9017"`) in whole `DATA_VALUE` fields emitted `${secret.pin}` instead of one-way `[REDACTED]`.
  4. Legacy unscoped `SanitizationContext` omitted `"aura."` and `"webdriver."` from `IGNORED_SYSTEM_PROPERTY_PREFIXES`.
  5. `AiSession.copySessionDataEntries` lacked a `source == target` self-copy guard (overwriting dynamic overrides with static values and stripping runtime/stored tracking), and `DefaultActionSanitizer.sanitizeToolCall` skipped nested `ObjectNode` arguments outside `branch` and `fill_form`.
- **Root Cause:**
  1. `LlmSanitizerHelper.MASKED_TOKEN_PATTERN` only exempted `[MASKED_...]`/`[REDACTED]` tokens and did not protect known `${varKey}` placeholders while masking raw secret substrings.
  2. `SanitizationContext.collectStepTemplates` and `AgentToolLoopStep` template walkers treated synthetic `"Substeps begining with ..."` container labels identically to authored scoping parent instructions.
  3. `SanitizationContext.buildContext` added all sensitive `getRuntimeVariableNames()` to `referencedSensitiveKeys` prior to checking `isNamedAsWordInTemplates`, and `DefaultActionSanitizer.sanitizeTextInternal` applied Tier 3 whole-value `${key}` substitution without checking `LlmSanitizerHelper.isNonTrivialSecret`.
  4. Prefix list drift between `SessionData.isFrameworkConfigKey` and `SanitizationContext.IGNORED_SYSTEM_PROPERTY_PREFIXES`.
  5. Missing identity guard in `AiSession.copySessionDataEntries` and textual/array-only filtering in `DefaultActionSanitizer.sanitizeToolCall`.
- **Detection Gap ("What did we miss?"):**
  Earlier PR #630 tests used non-key-colliding secret values (e.g., `"SecretPass123"`), constructed synthetic compound steps without `"Substeps begining with ..."` parent titles, did not test untrusted DOM masking on unrelated later steps after `putStored(..., true)` or trivial Tier 3 PIN exact matches in `DATA_VALUE`, and did not test `-Daura.*`/`-Dwebdriver.*` in unscoped mode, self-copy `SessionData`, or nested `ObjectNode` arguments in `sanitizeToolCall`.
- **Resolution:**
  1. **`LlmSanitizerHelper` & `DefaultContextSanitizer`:** Added `collectKnownPlaceholderKeys(SessionData, PlaybookStep)` and extended `MaskingContext` (`\$\{([^{}]+)\}` group) to preserve known `${var}` placeholders verbatim while recursively masking unknown `${...}` spans (e.g., untrusted DOM `${SecretPass123}` -> `${[REDACTED]}` / `${[MASKED_VAR_...]}`), wired across `sanitizeRequest`, `toSanitizedRequest`, `maskSensitiveForDisplay`, and `DefaultContextSanitizer`.
  2. **`SanitizationContext` & `AgentToolLoopStep`:** Added `SanitizationContext.isSyntheticSubstepsParentTitle(PlaybookStep)` and skipped synthetic `"Substeps begining with "` / `"Substeps beginning with "` parent labels in `addNodeTemplates`, `hasTemplatePlaceholders`, and `collectStepTemplatePlaceholders` while preserving real authored scoping parents.
  3. **`SanitizationContext` & `DefaultActionSanitizer`:** Moved runtime/stored `referencedSensitiveKeys` registration inside `isNamedAsWordInTemplates`, and gated Tier 3 whole-value `${key}` emission in `DefaultActionSanitizer.sanitizeTextInternal` on `LlmSanitizerHelper.isNonTrivialSecret(rawVal)`.
  4. **`SanitizationContext`:** Added `"aura."` and `"webdriver."` to `IGNORED_SYSTEM_PROPERTY_PREFIXES`.
  5. **`AiSession` & `DefaultActionSanitizer`:** Added `source == target` guard in `AiSession.copySessionDataEntries` and replaced `sanitizeTextOrArrayField` with recursive `sanitizeJsonFieldValue` / `sanitizeJsonObject` / `sanitizeJsonArray` in `DefaultActionSanitizer.sanitizeToolCall`.
- **Safety Net Added:**
  - `neodymium-core`:
    - `LlmSanitizerHelperTest`: added `testOutboundMaskingPreservesKnownPlaceholdersMatchingSecretValueWhileRedactingUnknownDomPlaceholders` and `testStoredSensitiveVariableNotReversibleInUntrustedDomOnUnrelatedLaterStep`.
    - `DefaultContextSanitizerTest`: added `testTrustedPromptPreservesKnownSensitiveAndNonSensitivePlaceholdersMatchingSecretValue`.
    - `DefaultActionSanitizerTest`: added `testSyntheticSubstepsParentTitleDoesNotLeakPlaceholdersOrDoubleBudget`, `testTrivialUnreferencedTier3PinRedactsInsteadOfExposingVariablePlaceholder`, `testUnscopedSanitizationExcludesAuraAndWebdriverSystemProperties`, and `testSanitizeToolCallRecursivelySanitizesNestedObjectArguments`.
    - `AiSessionTest`: added `testExecuteWithSameSessionDataPreservesDynamicOverridesAndFlags`.
    - Verified targeted `neodymium-core` suite (`PlaybookRecorderTest` 12, `DefaultActionSanitizerTest` 26, `AiSessionTest` 38, `PlaybookToolReplayTest` 35, `SessionDataTest` 30, `AgentToolLoopStepTest` 150, `LlmSanitizerHelperTest` 32, `DefaultContextSanitizerTest` 6, `ToolCallPlaceholderGuardTest` 13, `ToolCallVariableResolverTest` 19, `NavigationProvenanceInterceptorTest` 19): `380` tests run, `0` failures, `0` errors, `0` skipped.
  - `neodymium-e2e-tests`:
    - Verified `ActionSanitizerScopingMockTest`: `4` tests run, `0` failures, `0` errors, `0` skipped.
