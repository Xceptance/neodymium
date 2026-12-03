# [DEF-20261203-1129] `NavigationProvenanceInterceptor` Rejects URLs with Trailing Slash Followed by Sentence-Ending Punctuation

- **Status:** `Resolved`
- **Opened:** 2026-12-02 14:44
- **Closed:** 2026-12-03 11:30
- **Component:** `neodymium-core` (`NavigationProvenanceInterceptor`)
- **Scope:** `Framework` & `Logic`
- **Issue:** GitLab #191
- **Symptom:**
  Mid-test `navigate(...)` calls (when the active browser tab is not blank, so Rule A does not apply) are blocked on Turn 1 (`RETRY_WITH_FEEDBACK`) and hard-rejected on Turn 2 (`REJECT`) when the step instruction contains a URL with a trailing slash immediately followed by sentence-ending punctuation (`.`, `?`, `!`). Observed in Canyon `PingTest.yaml` (Step 3):
  - Step instruction: `Open the Canyon homepage URL https://www.canyon.com/de-de/.`
  - Agent tool call: `navigate(url="https://www.canyon.com/de-de/")`
  - Result: `Policy violation: Navigation to '${canyon.url}' was blocked because that exact URL, host, or path does not match the current step instruction.`
- **Root Cause:**
  1. `buildParsedTarget` strips the trailing `/` from `https://www.canyon.com/de-de/` to produce `basePathLower = "/de-de"`.
  2. When `hasValidRelativeRightBoundary` matched `"/de-de"` against `.../de-de/.`, `next` was `'/'` and `text.charAt(end + 1)` was `'.'`. The `next == '/'` branch only accepted end-of-string, whitespace, or `isClosingDelimiterOrQuote(...)`, rejecting `.`, `?`, and `!`.
  3. Similarly, `containsHostWithCompatiblePath` classified a root URL's trailing `/` followed by sentence-ending punctuation (e.g., `Open https://www.canyon.com/.`) as an explicit non-root path (`instructionHasExplicitPathAfterHost == true`), causing `matchesRelativeProvenance` to require quoted `"/"` and falsely reject `navigate("https://www.canyon.com/")`.
- **Detection Gap ("What did we miss?"):**
  Existing unit tests in `NavigationProvenanceInterceptorTest` covered `"/cart."`, `"/cart/"`, `"\"/cart/\""`, and `"/cart?"` individually, but never tested a trailing `/` immediately followed by sentence-ending punctuation (`.`, `?`, `!`) on either non-root or root URLs.
- **Resolution:**
  1. Added `isTerminalBoundary(text, pos)` and `isSentenceEndingPunctuation(text, pos)` helpers in `NavigationProvenanceInterceptor` so `.`, `?`, and `!` are treated as sentence-ending punctuation only when immediately followed by a terminal boundary (EOF, whitespace, or closing delimiter/quote).
  2. Updated `hasValidRelativeRightBoundary` so a trailing `'/'` accepts `isTerminalBoundary(text, end + 1) || isSentenceEndingPunctuation(text, end + 1)` while still blocking parent-path truncation (`/.well-known`, `/./sub`, `/..`), query stripping (`/?lang=en`), and non-punctuation segments (`/!promo`).
  3. Updated `containsHostWithCompatiblePath` so a root URL's trailing `'/'` followed by sentence-ending punctuation is not misclassified as an explicit path.
- **Safety Net Added:**
  - Added `NavigationProvenanceInterceptorTest.testTrailingSlashFollowedBySentencePunctuationAndTruncationGuards` covering non-root URLs, relative paths, and root URLs with trailing `/` + `.` / `?` / `!`, alongside negative regression assertions for `/?lang=en`, `/.well-known`, `/./sub`, `/..`, `/!promo`, and path escape.
