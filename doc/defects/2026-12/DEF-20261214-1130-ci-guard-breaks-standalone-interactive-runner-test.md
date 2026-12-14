# [DEF-20261214-1130] `NeodymiumAiRunnerTest` Standalone Interactive Abort Test Fails Under CI Non-Interactive Guard

- **Status:** `Resolved`
- **Opened:** 2026-12-14 11:03
- **Closed:** 2026-12-14 11:37
- **Component:** `neodymium-core` (`AiConfiguration`, `NeodymiumAiRunner`, `NeodymiumAiRunnerTest`)
- **Scope:** `Test Harness & Fixtures` / `AI/Interactive-Console`
- **Issue:** GitLab #222 (https://gitlab.xceptance.de/testautomation/test-automation-team-tasks/-/work_items/222); follow-up to GitLab #77 (PR #617) and GitLab #211 (PR #621)
- **Symptom:**
  When executing `neodymium-core` unit tests in a CI environment (`CI=true`, `GITHUB_ACTIONS=true`, `GITLAB_CI=true`, or `JENKINS_URL` set), `NeodymiumAiRunnerTest.testAfterEachStopsStandaloneConsoleServerWhenAbortedDuringFinalPause` failed at line 2721 with:
  `Standalone interactive beforeEach must create and register InteractiveConsoleServer ==> expected: <true> but was: <false>`.
- **Root Cause:**
  1. PR #621 (`gl-211`, commit `b40227e36`) added a CI fail-fast guard in `AiConfiguration.isInteractive()` that forces `false` whenever standard CI environment variables are set, while providing only a package-private `AiConfiguration(Function<String, String> envLookup)` constructor usable within `org.neodymium.ai.config`.
  2. PR #617 (`gl-77`, commit `c3a67ea5a`) was authored before PR #621 merged and added `NeodymiumAiRunnerTest.testAfterEachStopsStandaloneConsoleServerWhenAbortedDuringFinalPause` in `org.neodymium.ai.junit`, relying on `new NeodymiumAiRunner()` and `AiConfiguration.getInstance()` (which always reads `System::getenv`).
  3. Under CI, `NeodymiumAiRunner.AiInvocationExtension.executeBeforeEach()` received `config.isInteractive() == false` and skipped instantiating `InteractiveConsoleServer`, causing the test's registration assertion to fail.
- **Detection Gap ("What did we miss?"):**
  PR #617 was validated against a branch predating PR #621 and merged cleanly because both PRs touched disjoint files; no CI merge-queue re-run caught the cross-PR interaction before merge. Additionally, `NeodymiumAiRunner` had no dependency-injection seam for `AiConfiguration`, so unit tests could not deterministically exercise both non-CI and CI runner behavior regardless of host environment variables.
- **Resolution:**
  1. Widened `AiConfiguration(final Function<String, String> envLookup)` from package-private to `public` so tests outside `org.neodymium.ai.config` can construct isolated configurations without mutating global singleton state.
  2. Added a package-private `NeodymiumAiRunner(final Supplier<AiConfiguration> configurationSupplier)` constructor (defaulting `public NeodymiumAiRunner()` to `AiConfiguration::getInstance`) and wired the supplier into `provideTestTemplateInvocationContexts` and `AiInvocationExtension.executeBeforeEach`.
  3. Updated `NeodymiumAiRunnerTest.testAfterEachStopsStandaloneConsoleServerWhenAbortedDuringFinalPause` to use `new NeodymiumAiRunner(() -> new AiConfiguration(key -> null))`, keeping the production `gl-211` CI guard completely intact.
- **Safety Net Added:**
  - `neodymium-core`: Updated `NeodymiumAiRunnerTest.testAfterEachStopsStandaloneConsoleServerWhenAbortedDuringFinalPause` to execute deterministically under both non-CI and CI (`CI=true`, `GITHUB_ACTIONS=true`) environments.
  - `neodymium-core`: Added `NeodymiumAiRunnerTest.testBeforeEachSuppressesStandaloneConsoleServerInCiEnvironment` to verify end-to-end that `NeodymiumAiRunner` suppresses standalone `InteractiveConsoleServer` startup, skips console `WebDriver` creation, and completes `afterEach` without blocking when `CI=true` and `neodymium.ai.interactive=true`.
