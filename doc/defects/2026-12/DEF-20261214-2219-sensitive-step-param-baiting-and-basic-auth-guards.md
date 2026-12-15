# [DEF-20261214-2219] Sensitive Step Parameter Annotation Baiting `[SENSITIVE_VALUE]` and Basic Auth Guard Misguidance

- **Status:** `Resolved`
- **Opened:** 2026-12-14 18:30
- **Closed:** 2026-12-14 22:19
- **Component:** `neodymium-core` (`AgentToolLoopStep`, `ToolCallPlaceholderGuard`, `NavigationProvenanceInterceptor`)
- **Scope:** `Framework` (`AI/Prompting`, `AI/Sanitization`, `AI/Guards`)
- **Issue:** [GitLab #225](https://gitlab.xceptance.de/testautomation/test-automation-team-tasks/-/work_items/225) (related: [GitHub #487](https://github.com/Xceptance/neodymium/issues/487), commit `21180064c`)
- **Symptom:**
  After merging `fix/neo-gh-487-action-sanitizer-placeholder-scoping` (`21180064c`) into `feat/parallel-e2e-test-execution` (`98e588894`), 3 of 4 live Basic Auth tests in `BasicAuthNavigateIntegrationTest` regressed in Jenkins Build #324 (after 8/8 had passed in Build #320):
  1. `testNavigateWithBasicAuthViaSelenideProxy` failed asserting `"Basic Auth Success"` because the browser navigated literally to `http://neodymium:%5BSENSITIVE_VALUE%5D@localhost:46763/basic-auth/protected`.
  2. `testNavigateWithWrongBasicAuthFailsFast` failed asserting `"401 Unauthorized"` because Turn 2 omitted `username` and `password` after guard rejection, producing a blank page with 0 body children.
  3. `testNavigateWithBasicAuthViaBiDi` (plus cascading `[2]` `REPLAY_STRICT` `FileNotFoundException`) failed asserting `"Basic Auth Success"` after sending a non-placeholder password (logged as `***` instead of `"${basicAuth.password}"`), causing Firefox BiDi to cancel repeated 401 auth challenges.
- **Root Cause:**
  1. **Prompt baiting in `AgentToolLoopStep`:** `buildStepParametersAnnotation` formatted sensitive variables inline alongside resolved non-sensitive literals as `${basicAuth.password}=[SENSITIVE_VALUE]`, and `### Active Session Variables:` formatted sensitive stored variables as `- key: "[SENSITIVE_VALUE]"`, baiting LLMs to copy literal `"[SENSITIVE_VALUE]"` or malformed quoted/bare placeholders into tool call arguments. Single-shot placeholder guard fallback also forwarded `placeholderGuard.feedbackMessage()` instead of `placeholderGuard.rejectionResult().content()`, discarding the `recommendation` clause.
  2. **Missing sentinel, bare-name, and quoted-placeholder checks in `ToolCallPlaceholderGuard`:** `validateAndSanitize` exited early with `allow` whenever `!argsString.contains("${") && !hasAssertCountVar`, letting literal sentinels (`[SENSITIVE_VALUE]`, `[REDACTED]`, `%5BSENSITIVE_VALUE%5D`, `%5BREDACTED%5D`, unmapped `[MASKED_*]`), bare sensitive variable names (`"basicAuth.password"`), and quoted pure sensitive/credential placeholders (`"'${basicAuth.password}'"`, `"'${basicAuth.user}'"`) reach `NavigationProvenanceInterceptor` or tool execution unchecked.
  3. **Misleading feedback and credential-matching loopholes in `NavigationProvenanceInterceptor`:** `validateBasicAuthProvenance` returned `UNCOMMANDED_AUTH_RECOMMENDATION` (`"Call 'navigate' with only 'url' and omit 'username' and 'password'..."`) even on steps that explicitly commanded HTTP Basic Auth, driving Turn 2 to drop credentials or stuff `[SENSITIVE_VALUE]` into URL userInfo. In addition, `credentialMentionedInInstruction` allowed quoted placeholders (`"'${basicAuth.password}'"`) via substring match and bare variable names (`"basicAuth.password"`) matching inside `${basicAuth.password}`.
- **Detection Gap ("What did we miss?"):**
  Unit and mock E2E tests added for `#487` (`AgentToolLoopStepTest`, `ToolCallPlaceholderGuardTest`, `NavigationProvenanceInterceptorTest`, `ActionSanitizerScopingMockTest`) exercised non-sensitive step parameters and valid placeholders without covering sensitive parameters in `buildStepParametersAnnotation` / `Active Session Variables`, literal/URL-encoded sentinel tokens in tool arguments without `${...}`, quoted or bare credential placeholders, single-shot placeholder-guard `recommendation` propagation, or `NavigationProvenanceInterceptor` feedback when a Basic Auth credential step receives an invalid password.
- **Resolution:**
  1. **`AgentToolLoopStep`:**
     - Split `buildStepParametersAnnotation` into `nonSensitiveParams` (`${key}="value"`) and `sensitivePlaceholders`, never emitting `[SENSITIVE_VALUE]` and appending an explicit verbatim `${...}` unquoted-placeholder directive for sensitive variables.
     - Updated `### Active Session Variables:` to hide sensitive values behind explicit verbatim `${key}` guidance instead of `"[SENSITIVE_VALUE]"`.
     - Updated single-shot placeholder guard fallback to forward `placeholderGuard.rejectionResult().content()` (falling back to `feedbackMessage()`).
  2. **`ToolCallPlaceholderGuard`:**
     - Added pre-check A blocking literal and URL-encoded sentinel tokens (`[SENSITIVE_VALUE]`, `[REDACTED]`, `%5BSENSITIVE_VALUE%5D`, `%5BREDACTED%5D`, `[MASKED_VAR_*]`, `[MASKED_URL_PASSWORD_*]`) across arguments regardless of `${...}` presence (exempting tokens literally authored in step templates via `SanitizationContext.containsVerbatimInTemplates`).
     - Added pre-check B blocking bare sensitive variable names in primary data/URL fields without `${...}`.
     - Added pre-check C blocking pure sensitive or navigate `username`/`password` placeholders wrapped in literal quotes (`'${var}'` / `"${var}"`) while preserving quoted non-sensitive assertions.
  3. **`NavigationProvenanceInterceptor`:**
     - Rejected quoted credential placeholders on Basic Auth steps with unquoted-placeholder retention guidance (and disallowed quoted placeholders in `credentialMentionedInInstruction` / `credentialKnownInSessionData`).
     - Stripped `${...}` spans before bounded-token checks in `credentialMentionedInInstruction` so bare variable names cannot match inside `${var}`.
     - Added step-credential detection (`hasPositiveBasicAuthCue`, sensitive non-URL step placeholders, or single matched credential without negation) so Basic Auth steps receive actionable placeholder-preserving guidance instead of `UNCOMMANDED_AUTH_RECOMMENDATION`, while preserving `UNCOMMANDED_AUTH_RECOMMENDATION` on non-auth and negated steps.
- **Safety Net Added:**
  - `neodymium-core`:
    - `AgentToolLoopStepTest`: added `testSensitiveStepParameterAnnotationAndActiveSessionVariablesOmitBaitToken` and `testSingleShotPlaceholderGuardRetryForwardsRecommendationAndResolvesSensitiveCredential`.
    - `ToolCallPlaceholderGuardTest`: added `testLiteralSentinelsBlockedAcrossArgsWithAndWithoutPlaceholdersAndVerbatimExemption` and `testBareSensitiveVarNamesAndQuotedCredentialPlaceholdersBlocked`.
    - `NavigationProvenanceInterceptorTest`: added `testBasicAuthRejectionOnCredentialStepGuidesPlaceholderRetentionAndRejectsQuotedOrBareVars`.
    - Verified targeted `neodymium-core` suite (`ToolCallPlaceholderGuardTest`, `NavigationProvenanceInterceptorTest`, `AgentToolLoopStepTest`, `AgentToolLoopStepLogRedactionTest`, `DefaultActionSanitizerTest`, `DefaultContextSanitizerTest`, `LlmSanitizerHelperTest`, `BasicAuthHelperTest`): `243` tests run, `0` failures, `0` errors, `0` skipped.
  - `neodymium-e2e-tests`:
    - Verified mock E2E regression test `ActionSanitizerScopingMockTest`: `2` tests run (`FORCE_RECORDING`, `REPLAY_STRICT`), `0` failures, `0` errors, `0` skipped.
    - Verified live E2E regression suite `BasicAuthNavigateIntegrationTest` (`-PLiveAPI`): `8` tests run across live `FORCE_RECORDING` and `REPLAY_STRICT` (CDP Chrome, BiDi Firefox, Selenide Proxy, no-auth, wrong credentials), `0` failures, `0` errors, `0` skipped; every live scenario emitted `"${basicAuth.password}"` / `"${basicAuth.wrongPassword}"` on Turn 1 with zero `[SENSITIVE_VALUE]` baiting, zero guard misguidance, and zero plaintext secret leaks.
