# [DEF-20261211-0729] Sensitive Neodymium Configuration, System Properties, and Inline URL Credentials Leak to LLM Prompts

- **Status:** `Resolved`
- **Opened:** 2026-12-11 06:58
- **Closed:** 2026-12-11 07:29
- **Component:** `neodymium-core` (`SessionData`, `YamlPlaybookParser`, `DefaultContextSanitizer`, `LlmSanitizerHelper`)
- **Scope:** `Framework` & `Security`
- **Issue:** GitLab #219
- **Symptom:**
  When a playbook step referenced a sensitive Neodymium configuration property (e.g., `${neodymium.basicauth.password}` / `${neodymium.basicAuth.password}`) or a sensitive JVM `-D` system property, the resolved plaintext secret was sent unmasked to the LLM in the prompt and echoed back in `navigate(...)` tool call arguments. Similarly, inline URL credentials (`https://user:password@host`) were transmitted to the LLM unmasked in prompts, multi-turn tool-call history, DOM state, and text attachments.
- **Root Cause:**
  1. `SessionData.getEntry(key)` resolved fallback values from `Neodymium.getData()`, `System.getProperty(key)`, and `Neodymium.configuration().getProperty(key)` with hardcoded `sensitive = false`.
  2. `SessionData.getRawSensitiveData()` only inspected `staticData` and `dynamicData` (and did not leniently resolve nested `${...}` aliases inside `staticData`), omitting sensitive Neodymium configuration and JVM system properties.
  3. `YamlPlaybookParser` stored flattened YAML `properties:` / `_properties:` entries in `datasetMap` with hardcoded `sensitive = false`.
  4. `DefaultContextSanitizer` and `LlmSanitizerHelper` lacked pattern-based masking/redaction for inline URL userinfo credentials (`scheme://user:password@host`), and `toSanitizedRequest()` skipped sanitizing text attachments, messages, and tool calls when `sensitiveMap` was empty.
- **Detection Gap ("What did we miss?"):**
  Existing unit tests in `SessionDataTest`, `DefaultContextSanitizerTest`, and `LlmSanitizerHelperTest` only populated secrets via `sessionData.putDynamic(..., true)` or `staticData`, never testing secrets sourced from `Neodymium.configuration()`, JVM system properties, YAML `properties:`, or inline URL credentials across multi-turn requests and attachments.
- **Resolution:**
  1. Centralized `SessionData.isSensitiveKey(String)` and `SessionData.isSensitivePropertyEntry(String, String)` to detect sensitive keys (`password`, `passwd`, `passphrase`, `secret`, `private`, `sensitive`, `apiKey` / `api_key` / `api-key` / `api.key`, and singular `token`) while excluding non-secret policy/tuning keys (such as `neodymium.dataUtils.password.*`, `neodymium.testData.password.*`, `tokenBudget`, plural `tokens`, and tuning suffixes) as well as blank and boolean flag values. Delegated `YamlPlaybookParser` (including YAML `properties:` / `_properties:`) to `SessionData`.
  2. Updated `SessionData.getEntry(key)` to mark sensitive fallback properties as `sensitive = true` and track referenced fallback key names (`resolvedSensitiveFallbackKeys`), and updated `SessionData.getRawSensitiveData()` to collect sensitive entries in priority order (`dynamicData` -> `staticData` with lenient placeholder resolution -> referenced fallback keys -> runtime `Neodymium.getData()` -> ambient JVM system properties -> ambient `Neodymium.configuration()` excluding unreferenced raw OS env vars) without allowing ambient keys to hijack explicit variable names.
  3. Added `LlmSanitizerHelper.maskPromptUrlCredentials(...)` (reversible `[MASKED_URL_PASSWORD_N]` tokens for trusted `Role.USER` prompt URLs across multi-turn conversations, folded into `toSanitizedRequest()`'s `MaskingContext` and unmasked via `JsonNode` AST traversal in `unmaskResponse()`) and `LlmSanitizerHelper.redactUrlCredentials(...)` (one-way `[REDACTED]` redaction for untrusted SUT DOM state, `Role.TOOL` outputs, text attachments, and `maskSensitiveForDisplay()`).
- **Safety Net Added:**
  - `SessionDataTest`: `testIsSensitiveKeyDistinguishesSecretsFromTuningAndPolicyKeys` (including word-boundary checks for `secretAccount`/`password.account` vs `tokenCount` and unresolved `${...}` guards), `testSensitiveSystemAndNeodymiumConfigPropertiesMarkedSensitiveAndCollected`, `testExplicitStaticSensitiveVariableTakesPrecedenceOverAmbientConfigWithSameValue`.
  - `DefaultContextSanitizerTest`: `testSanitizeMasksSensitiveConfigAndSystemProperties`, `testSanitizeInlineUrlCredentialsReversibleInPromptAndOneWayInState`.
  - `LlmSanitizerHelperTest`: `testSanitizeAndUnmaskSensitiveConfigAndSystemPropertiesEndToEnd`, `testMultiTurnInlineUrlCredentialsStayMaskedAcrossTurnsAndUnmaskForExecution`, `testRedactUrlCredentialsInAttachmentsAndFalsePositiveGuards`.
  - `YamlPlaybookParserTest`: `testYamlPropertiesClassifySensitiveEntriesAndIgnoreNonSecretFlags`.
