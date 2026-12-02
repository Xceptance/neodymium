# [DEF-20261130-1320] Gemini Thinking Budget Exhaustion Causes Truncated JSON and PlaybookLinter False Zero Findings

- **Status:** `Resolved`
- **Opened:** 2026-11-30 13:07
- **Closed:** 2026-11-30 13:20
- **Component:** `neodymium-core` (`ResponseSchema`, `AiConfiguration`, `LlmResponse`, `LlmSanitizerHelper`, `GeminiLlmProvider`, `OpenAiLlmProvider`, `MistralLlmProvider`, `VertexAiLlamaProvider`, `PlaybookLinterPrompt`, `PlaybookLinter`, `PostFlightPlaybookLinter`, `QualityJudgePrompt`, `QualityJudgeToolInterceptor`, `VerifyOutcomeStep`)
- **Scope:** `Core Engine` & `AI Client / Linter`
- **Issue:** GitLab `#182`
- **Symptom:**
  In Jenkins build #310 (`gemini-3.8-flash`), `GeminiLlmProvider` logged 32 `finishReason: LENGTH` truncations across the live suite (21× Pre-flight Playbook Linter at `maxOutputTokens=8192`, 7× Quality Judge logging `2048`, 4× Semantic Outcome Verification at `8192`). Thinking tokens consumed ~96% of `maxOutputTokens` (e.g., `thoughtsTokenCount = 7860`, `outputTokenCount = 328` on `8192`), cutting off JSON mid-stream. `PrelinterRuleMatrixLiveTest#testTemporalFlowAnomaly_English_CloudIam` failed (`Expected at least one linter finding`), while 20 other truncated pre-flight linter calls silently returned `PlaybookLinterResult.success(emptyList)` and logged `"0 advisory finding(s) detected."`
- **Root Cause:**
  1. `ResponseSchema.resolveMaxOutputTokens` used tight non-thinking-era caps (`2048` for `JUDGE`/`null`, `4096` for `TEXT`, `8192` for `ACTIONS`/`ASSERTION`/`LINTER`) with no `AiConfiguration` property override, and all four LangChain4j providers omitted `maxOutputTokens` from `modelCache` keys.
  2. `QualityJudgePrompt.compileRequest(...)` and `compileDiscussionRequest(...)` passed `null` as `responseSchema` instead of `ResponseSchema.JUDGE`, causing `GeminiLlmProvider.getChatModel(...)` to resolve `TEXT` (`4096`) while the truncation warning logged `resolveMaxOutputTokens(null)` (`2048`) and bypassing judge-specific configuration.
  3. `LlmResponse` lacked `truncated` and `finishReason` fields, `LlmSanitizerHelper.unmaskResponse(...)` rebuilt `LlmResponse` without truncation metadata, and `GeminiLlmProvider.chat(...)` dropped `FinishReason.LENGTH` after logging a `WARN` without retrying or handling truncated partial tool-call arguments.
  4. `PlaybookLinterPrompt.parseResponse(...)` returned an empty list on blank/non-JSON payloads, swallowed Jackson parse exceptions in an empty `catch (final Exception ignored)` block, and silently returned empty when `"findings"` was absent—including when `LlmResponseSanitizer.findLastValidJson(...)` extracted an earlier complete inner finding object from a multi-finding payload truncated mid-way through a later finding—causing `PlaybookLinter.lintWithResult(...)` to report `PlaybookLinterResult.success(emptyList)`.
- **Detection Gap ("What did we miss?"):**
  `PlaybookLinterPromptTest#testParseInvalidOrEmptyResponse` explicitly asserted that blank and invalid payloads returned an empty list, masking silent parse failures. No unit tests in `GeminiLlmProviderTest` or `PlaybookLinterTest` simulated `FinishReason.LENGTH`, thinking-token exhaustion, mid-finding truncated JSON, `AiConfiguration` output token overrides, or `ResponseSchema.JUDGE` propagation on `QualityJudgePrompt`.
- **Resolution:**
  1. Raised thinking-aware defaults in `ResponseSchema.resolveMaxOutputTokens` to `16384` (`ACTIONS`, `ASSERTION`, `LINTER`) and `8192` (`JUDGE`, `TEXT`, `null`), added `AiConfiguration.getMaxOutputTokens(ResponseSchema)` and `getMaxOutputTokens(String, int)` supporting global `neodymium.ai.maxOutputTokens` and per-role `neodymium.ai.<role>.maxOutputTokens` overrides, updated `QualityJudgePrompt` to pass `ResponseSchema.JUDGE`, and documented the options in `config/ai.properties` and the archetype template.
  2. Extended `LlmResponse` with backward-compatible `boolean truncated` and `String finishReason` metadata (preserving existing 3-, 4-, and 5-arg constructors plus adding a 6-arg convenience constructor and `isTruncated()`), propagated both in `LlmSanitizerHelper.unmaskResponse(...)` and across `GeminiLlmProvider`, `OpenAiLlmProvider`, `MistralLlmProvider`, and `VertexAiLlamaProvider`, and included `maxOutputTokens` in every provider's `modelCache` key.
  3. Implemented a hybrid single recovery retry in `GeminiLlmProvider.chat(...)` outside `LlmRetryHelper`: on `FinishReason.LENGTH`, doubles `maxOutputTokens` up to Gemini's `65536` ceiling, steps down `ReasoningEffort` one tier (`HIGH -> MEDIUM -> LOW -> OFF`) when thinking consumed `>= 50%` of the budget or the token cap cannot increase, sums `TokenUsage` across both attempts, guards truncated partial tool-call argument parsing, and surfaces final truncation metadata.
  4. Updated `PlaybookLinterPrompt.parseResponse(...)` to throw `IllegalArgumentException` on empty, unparseable, truncated, or `"findings"`-missing JSON while keeping `{"findings": []}` valid; updated `PlaybookLinter.lintWithResult(...)` to return `PlaybookLinterResult.failure(...)` without populating `KEY_PLAYBOOK_LINTER_FINDINGS` on null/truncated/malformed responses; and guarded `PostFlightPlaybookLinter`, `VerifyOutcomeStep`, and `QualityJudgeToolInterceptor` against `response.isTruncated()`.
- **Safety Net Added:**
  - `ResponseSchemaTest#testResolveMaxOutputTokens`
  - `AiConfigurationTest#testGetMaxOutputTokensDefaultsAndOverrides`
  - `LlmRequestResponseTest#testLlmResponseTruncationConstructorsAndNormalization`
  - `LlmSanitizerHelperTest#testUnmaskResponsePreservesTruncationMetadata`
  - `GeminiLlmProviderTest#testExtractThoughtsTokens`
  - `GeminiLlmProviderTest#testMaxOutputTokensOverridesPropagatedToModelFactory`
  - `GeminiLlmProviderTest#testLengthTruncationWithoutThinkingDominanceRetriesWithDoubledCapAndCombinesUsage`
  - `GeminiLlmProviderTest#testLengthTruncationWithThinkingDominanceStepsDownReasoningEffort`
  - `GeminiLlmProviderTest#testLengthTruncationOnBothAttemptsStopsAfterOneRetryAndSurfacesTruncated`
  - `GeminiLlmProviderTest#testLengthTruncationAtMaxCeilingAndOffEffortSkipsRetry`
  - `GeminiLlmProviderTest#testLengthTruncationWithMalformedPartialToolCallRecoversOnRetry`
  - `PlaybookLinterPromptTest#testParseValidEmptyFindingsArrayReturnsEmptyList`
  - `PlaybookLinterPromptTest#testParseResponseRejectsEmptyMalformedAndTruncatedPayloads`
  - `PlaybookLinterTest#testLintWithResultFailsWhenResponseIsTruncated`
  - `PlaybookLinterTest#testLintWithResultFailsOnMalformedAndMidFindingTruncatedJson`
  - `PlaybookLinterTest#testLintWithResultSucceedsOnValidEmptyFindingsArray`
  - `QualityJudgePromptTest#testCompileRequest`
  - `QualityJudgePromptTest#testCompileDiscussionRequestAndParseStatus`
