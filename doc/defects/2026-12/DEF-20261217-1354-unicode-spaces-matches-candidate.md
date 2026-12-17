# [DEF-20261217-1354] BrowserToolProvider.matchesCandidate Fails to Collapse Unicode Spaces (NBSP, NNBSP, Thin Space)

- **Status:** `Resolved`
- **Opened:** 2026-12-17 13:48
- **Closed:** 2026-12-17 13:58
- **Component:** `neodymium-core` (`BrowserToolProvider`)
- **Scope:** `Framework` (`Text Assertion Matching / Unicode Whitespace Normalization`)
- **Issue:** GitLab #228 (`testautomation/test-automation-team-tasks`)
- **Symptom:**
  `assert_text` (and callers of `BrowserToolProvider.matchesCandidate(...)`) failed against DOM elements containing Unicode whitespace characters—such as non-breaking space (`\u00a0`, e.g., `Step 2\u00a0/\u00a04`, `€\u00a0449,00`), narrow no-break space (`\u202f`, e.g., `6\u202fMonaten`), or thin space (`\u2009`)—when the expected text or regex pattern used standard ASCII spaces (`"2 / 4"`, `"€ 449,00"`, `"6 Monaten"`) or `\s`.
- **Root Cause:**
  1. In `BrowserToolProvider.matchesCandidate(...)`, both Tier 3 (`collapsedExpected` / `collapsedCandidate`) and the regex whitespace-collapsed fallback (`candidate.replaceAll("\\s+", " ")`) used Java's ASCII-only `\s+` pattern without `Pattern.UNICODE_CHARACTER_CLASS`, which only matches `[ \t\n\x0B\f\r]` and ignores Unicode `White_Space` separators (`\u00a0`, `\u202f`, `\u2009`, `\u2007`, etc.).
  2. `matchesCandidate(...)` relied on `String.isBlank()` for empty/blank fast-paths, and `Character.isWhitespace` treats non-breaking spaces (`\u00a0`, `\u2007`, `\u202f`) as non-blank, creating an asymmetry between `"\u00a0"` and `"   "` under `exact=true` and empty-expected checks.
- **Detection Gap ("What did we miss?"):**
  Existing `matchesCandidate` unit tests in `BrowserToolProviderStabilityTest` (`testMatchesCandidateWithEmptyExpectedText` and `testMatchesCandidateProgressiveMatchingLiteralEscapeAndWhitespace`) exercised only ASCII whitespace (`' '`, `\t`, `\r`, `\n`), leaving Unicode `White_Space` separators untested.
- **Resolution:**
  1. Added a precompiled `UNICODE_WHITESPACE_RUN = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS)` constant in `BrowserToolProvider` along with private helpers `collapseWhitespace(final String)` and `isUnicodeBlank(final String)`. This normalizes all 25 Unicode `White_Space` characters to a single ASCII space while preserving word/token boundaries and excluding zero-width format characters (`\u200b`, `\u00ad`, `\ufeff`).
  2. Updated `matchesCandidate(...)` Tier 3 collapsing, the regex whitespace-collapsed fallback (without trimming, preserving anchored regex semantics), and blank-string checks to use `collapseWhitespace(...)` and `isUnicodeBlank(...)`, while leaving raw pattern compilation unchanged (`Pattern.DOTALL | Pattern.CASE_INSENSITIVE`) so raw `\d`/`\w`/`\b` behavior is preserved.
- **Safety Net Added:**
  - `BrowserToolProviderStabilityTest`: added `testMatchesCandidateNormalizesUnicodeSpacesWhilePreservingBoundaries` covering NBSP (`\u00a0`), narrow no-break space (`\u202f`), thin space (`\u2009`), mixed/leading/trailing Unicode whitespace runs, reverse-direction Unicode spaces in `expectedText`, regex fallback with literal spaces and `\s+`, symmetric blank checks, token boundary preservation (`"1 4"` / `"1\u00a04"` must not match `"14"`), and zero-width space (`\u200b`) non-splitting.
