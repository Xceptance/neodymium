# [DEF-20261201-1428] Playwright `:has()` Nested-Pseudo/Relative-Combinator Evaluation & Locator Rules for Div-Tables and `:has-text`

- **Status:** `Resolved`
- **Opened:** 2026-12-01 13:24
- **Closed:** 2026-12-01 14:28
- **Component:** `neodymium-core` (`playwright-selector-evaluator.js`, `selenide-locator-rule.md`, `AgentToolLoopStep.java`)
- **Scope:** `Framework` & `AI Prompts`
- **Issue:** GitLab #190
- **Symptom:**
  1. Valid Playwright selectors combining `:has(...)` with leading relative combinators and nested text pseudo-classes (e.g., `div:has(> span:text-is("Subtotal")) > span:nth-child(2)`, `div:has(> span:text-is("Subtotal"))`, `div:has(> h3:text-is("Order Summary"))`, `div:has(> h3:has-text("Order Summary"))`) returned `0` matches in `verla.checkout.tailwind_by_claude` tests (Jenkins Build #310), forcing broken fallbacks.
  2. In `OrdinalIntegrationTest#testClickActionInThirdRowTailwindTable`, following Rule 2's `.myList > div:nth-of-type(3)` example produced `#tailwind-order-table .tw-row:nth-of-type(3) button`, which counted the preceding header `<div>` as the first `div` of type and clicked row 2 (`REF-102`) instead of row 3 (`REF-103`).
  3. In div-heavy storefronts (e.g., `verla.checkout.bad.basic.CheckoutTest`), generic `div:has-text("Add")` locators match enclosing inert wrapper `<div>` elements instead of the interactive leaf control (`<div class="add-btn product-quick-add">Add</div>`).
- **Root Cause:**
  1. **Evaluator regex truncation, recursion, and relative combinator gaps (`playwright-selector-evaluator.js`):**
     - `queryCssSingleRoot` and `matchesCompound` extracted pseudo-classes with flat non-balanced regexes (`/:has\((.*?)\)/i`, `/:text-is(...)/`, etc.), truncating nested parentheses inside `:has(...)`, leaving dangling `)` tokens in `nativeCss`, and leaking inner `:text-is(...)`/`:has-text(...)` predicates onto the outer candidate element.
     - `queryCssSingleRoot` recursed into itself instead of `evaluateCss([el], subSel)` when evaluating `:has(...)` (and `evaluateLayoutPseudo` used `queryCssSingleRoot` + `lastIndexOf(',')`), breaking combinators, comma-separated branches, and open Shadow DOM traversal inside `:has(...)`.
     - `evaluateCssBranch` ignored `tokens[0].combinator`, treating leading relative combinators (`>`, `+`, `~`) inside `:has(...)` as descendant lookups.
  2. **Prompt Rule 2 & locator guidance gaps:**
     - `selenide-locator-rule.md` and `AgentToolLoopStep.java` Rule 2 led with `.myList > div:nth-of-type(3)`, did not cover CSS-grid / `<div>`-based tables where header or separator `<div>` siblings shift `:nth-of-type(N)`/`:nth-child(N)`, and did not warn against clicking interactive controls via generic `div:has-text(...)` ancestor selectors.
- **Detection Gap ("What did we miss?"):**
  Existing `PlaywrightSelectorEvaluatorBrowserTest` only tested flat `div:has(#regular-button)` with no nested pseudo-classes, no leading relative combinators (`>`, `+`, `~`) inside `:has(...)`, and no multi-level wrapper DOM checks. Prompt rules covered HTML `<table>` and ARIA `role="row"` headers, overlooking pure CSS-grid `<div>` tables and generic `div:has-text(...)` click targets.
- **Resolution:**
  1. Replaced flat regex pseudo extraction in `neodymium-core/src/main/resources/ai-scripts/playwright-selector-evaluator.js` with a shared quote-, bracket-, escape-, and balanced-parenthesis scanner (`parseCompoundSelector`, `rewriteNeodymiumIds`, `findMatchingParen`, `findLastTopLevelComma`, `containsCustomPseudo`, `matchesElementPseudo`, `matchesTextMatches`, `matchesBranch`) used by both `queryCssInComposedScope` and `matchesCompound`.
  2. Routed `:has(...)` and layout-pseudo anchor evaluation through `evaluateCss`, unified composed-scope `:nth-match(...)` evaluation in `queryCssInComposedScope` (preserving preceding pseudos and avoiding Shadow DOM duplication), added memoized right-to-left complex selector support inside `:not(...)`/`:is(...)`/`:where(...)` (failing closed on malformed leading combinators in `:not(...)`), and updated `evaluateCssBranch` Step 0 to evaluate leading `>`, `+`, and `~` combinators via `findComposedChildren`, `findNextSibling`, and `findSubsequentSiblings`.
  3. Hardened `neodymium-core/src/main/resources/ai-prompts/selenide-locator-rule.md` and `AgentToolLoopStep.java` Rule 2 to warn against generic `div:has-text("...")` click targets and `.row-class:nth-of-type(N)`/`:nth-child(N)` in `<div>`-based tables/grids, prioritizing 0-based `>> nth=N` on the item/data-row selector.
- **Safety Net Added:**
  - Added 8 browser-backed regression tests to `PlaywrightSelectorEvaluatorBrowserTest` (`testHasWithRelativeChildAndNestedTextIsAndHasText`, `testHasWithNestedCombinatorsMultipleHasCommasAndQuotedParens`, `testHasWithRelativeSiblingCombinators`, `testHasWithRelativeChildPiercesOpenShadowDom`, `testExactTextLeafVsAncestorHasTextAndDivTableOrdinal`, `testNeodymiumAutomationIdsInsideNativeFunctionalPseudos`, `testNthMatchPreservesPrecedingPseudosAndDeduplicatesShadowDom`, `testComplexSelectorsInsideNotIsAndWhereWithCustomPseudos`) routed end-to-end through `PlaywrightBy.of(...)`.
  - Verified with `mvn test -pl neodymium-core -Dtest=PlaywrightSelectorEvaluatorBrowserTest,PlaywrightSelectorParserTest,PlaywrightSelectorLexerTest,PlaywrightByTest` (`47` tests run, `0` failures, `0` errors, `0` skipped).
