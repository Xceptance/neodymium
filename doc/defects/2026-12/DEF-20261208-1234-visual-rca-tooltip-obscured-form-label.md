# [DEF-20261208-1234] Visual RCA Omits Tooltip-Obscured Required Form Field Label

- **Status:** `Resolved`
- **Opened:** 2026-12-08 12:22
- **Closed:** 2026-12-08 12:34
- **Component:** `neodymium-core` (`DomFormValidationInspector`, `VisualRcaPrompt`, `VisualRcaStep`, `StateMachineRunner`, `visual-rca-prompt.md`), `neodymium-e2e-tests` (`FrenchMissingProvinceCheckoutTest`)
- **Scope:** `AI/Visual-RCA`
- **Issue:** GitLab #205
- **Symptom:**
  In Jenkins Build `#318` and local live LLM runs of `FrenchMissingProvinceCheckoutTest#testMissingProvinceFailureTriggersVisualRca` (line 132), Visual RCA accurately scored all four diagnostic rubrics (`targetPresence=MISSING`, `formValidation=ERROR_PRESENT`, `flowState=STUCK`, `obstruction=CLEAR`) and described the blocked submission spatially (*"a mandatory input field in the delivery address section (adjacent to 'VILLE') was left blank. The browser displayed a native '! Please fill out this field.' validation bubble..."*), omitting the literal `"Province"` field label and failing the assertion without printing the actual `rootCause` or `formValidation.analysis()`.
- **Root Cause:**
  1. Both Visual RCA execution paths (`StateMachineRunner.runVisualRca` for live playbook execution and `VisualRcaStep` for pipeline step execution) passed only the screenshot, page URL, page title, tool interactions, and preceding steps to `VisualRcaPrompt`, providing zero DOM form-validation metadata. When Chrome's native HTML5 validation tooltip visually sat over or adjacent to the `Province` label, the vision model obeyed `visual-rca-prompt.md`'s anti-hallucination rule and avoided guessing an obscured label.
  2. `visual-rca-prompt.md` Rule 2 restricted grounding exclusively to the screenshot, URL/title, preceding steps, and tool calls without authorizing active DOM form-validation metadata.
  3. `FrenchMissingProvinceCheckoutTest` did not null-guard `formValidation.analysis()` or include actual `rootCause` and `formValidation.analysis()` text in the assertion failure message.
- **Detection Gap ("What did we miss?"):**
  Existing `VisualRcaPromptTest`, `VisualRcaStepTest`, and `StateMachineRunnerTest` unit suites verified URL/title/tool-interaction prompt compilation and mock responses, with no test coverage for DOM `:invalid` control inspection, tooltip-obscured label grounding in `StateMachineRunner.runVisualRca` / `VisualRcaStep`, or non-leakage of sensitive `.value` / wrapping-`<label>` text.
- **Resolution:**
  1. Created `DomFormValidationInspector` (`neodymium-core`) to collect structural/constraint metadata for visible HTML5 `:invalid` controls (`input`, `select`, `textarea`) via `JavascriptExecutor`—capped at 5 entries, prioritizing `document.activeElement` (`[focused]`) and `:user-invalid` controls, filtering hidden/disabled/non-validating controls, guarding against null/non-JS/alert/exception cases, and strictly excluding `.value`, `.defaultValue`, `value` attributes, and nested form-control text inside wrapping `<label>` elements.
  2. Added an optional `activeFormValidationState` parameter/getter and `## Active Form Validation State` section (rendered only when visible `:invalid` controls exist) to `VisualRcaPrompt`, preserving all existing constructors.
  3. Wired `DomFormValidationInspector.collectActiveFormValidationState()` into both `StateMachineRunner.runVisualRca` and `VisualRcaStep`, and updated `visual-rca-prompt.md` Rules 2 and 3 to cross-reference active DOM validation metadata with the screenshot while avoiding misattribution to unrelated forms.
  4. Added null-safety and actual `rootCause` / `formValidation.analysis()` diagnostic output to the assertion in `FrenchMissingProvinceCheckoutTest`.
- **Safety Net Added:**
  - `neodymium-core`: `DomFormValidationInspectorTest` (formatting, `placeholder` fallback, cap/truncation, alert/exception/null guards, unexpected-`"value"` key filtering, and static verification that the inspection script never references `.value` or `.defaultValue`), `DomFormValidationInspectorBrowserTest` (headless Chrome tests for submit validation focus, wrapping `<label>`/`aria-labelledby`/`aria-label`/`placeholder`/`select`/`textarea`, hidden-control exclusion, 5-entry cap + focus priority, and sensitive `.value` / wrapping-`<label>` non-leakage), plus new DOM-grounding integration unit tests in `VisualRcaPromptTest`, `VisualRcaStepTest`, and `StateMachineRunnerTest`.
  - `neodymium-e2e-tests`: Enhanced diagnostic failure output in `FrenchMissingProvinceCheckoutTest`.
