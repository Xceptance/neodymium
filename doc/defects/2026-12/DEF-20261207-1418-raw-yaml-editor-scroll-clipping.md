# [DEF-20261207-1418] Raw YAML Editor Scroll Clipping When YAML Syntax Error Banner Is Displayed

- **Status:** `Resolved`
- **Opened:** 2026-12-07 14:00
- **Closed:** 2026-12-07 14:18
- **Component:** `aura-manager` (`dashboard-styles.css`, `fragments/editor.html`, `index.html`)
- **Scope:** `UI/Editor`
- **Issue:** GitLab #200
- **Symptom:**
  When opening a YAML playbook containing a syntax error in the Aura Manager editor, `#editorParseErrorBanner` (`YAML Syntax Error Detected — Loaded in Raw YAML Mode`) renders above `#rawEditorPanel`. On constrained laptop/compact viewports (or when `#consolePanel` is expanded), the bottom of `#rawYamlTextarea` overflows `.editor-code-panel` and `#rawEditorPanel` and is clipped by `.editor-raw-panel { overflow: hidden }`, cutting off the lower portion of the scrollbar and preventing users from scrolling to the end of the file (e.g., the `data:` section). In pre-fix reproduction at `1280x720` (`577px` inner viewport) with a `218.75px` parse error banner, `#rawYamlTextarea` was forced to `taHeight=400px` (`taBottom=891.16px`) inside a `40px` `#rawEditorPanel` (`rawBottom=464.16px`) and `.editor-code-panel` (`codeBottom=446.16px`), rendering the textarea completely off-bounds (`displayed: false`).
- **Root Cause:**
  1. `.raw-yaml-textarea` in `dashboard-styles.css` hardcoded `min-height: 400px` instead of `flex: 1 1 0%; min-height: 0;`, preventing `#rawYamlTextarea` from shrinking inside its bounded flex parent when `#editorParseErrorBanner` or `#consolePanel` reduced available vertical space.
  2. `.editor-raw-panel` used generous `20px 24px` vertical padding while `.editor-raw-panel > .editor-code-panel` lacked explicit `flex: 1 1 0%; min-height: 0; overflow: hidden;` containment and `.editor-container > .panel-header` lacked `flex-shrink: 0;`.
  3. `#editorParseErrorBanner` had unbounded inline styling and no `max-height` or internal `overflow-y: auto` on the `parseErrorMessage` block, allowing multi-line SnakeYAML tracebacks (`218.75px+`) to consume nearly all remaining `#editorPanel` height on laptop viewports.
- **Detection Gap ("What did we miss?"):**
  Existing `AuraManagerEditorUiTest` suites executed only at `1920x1080` with `#consolePanel` collapsed and without an active `#editorParseErrorBanner` on a multi-line file, masking the `400px` minimum height overflow. Neither browser UI tests nor `StaticResourceSyntaxTest` asserted flex containment (`textarea.bottom <= codePanel.bottom <= rawPanel.bottom <= editorPanel.bottom`) or bottom-of-file scroll reachability (`scrollTop + clientHeight == scrollHeight`).
- **Resolution:**
  1. Updated `.raw-yaml-textarea` in `dashboard-styles.css` to `flex: 1 1 0%; min-height: 0;` (removing `min-height: 400px`), tightened `.editor-raw-panel` padding to `10px 16px`, added `flex-shrink: 0` on `.editor-container > .panel-header`, and added `.editor-raw-panel > .editor-code-panel { flex: 1 1 0%; min-height: 0; overflow: hidden; }` and `.editor-raw-panel > .editor-code-panel > .panel-header { flex-shrink: 0; padding: 8px 14px; }`.
  2. Moved `#editorParseErrorBanner` and its message block styling into `.editor-parse-error-banner` (`flex-shrink: 0;`) and `.editor-parse-error-message` (`max-height: clamp(44px, 12vh, 110px); overflow-y: auto;`) in `dashboard-styles.css` and applied those classes in `fragments/editor.html` (plus `overflow: hidden` on the inline `.editor-code-panel` container).
  3. Bumped `dashboard-styles.css` cache buster in `index.html` to `?v=1.2.10`.
- **Safety Net Added:**
  - `aura-manager`: `AuraManagerEditorUiTest.testRawYamlEditorScrollNotClippedWhenParseErrorBannerDisplayed` (verifying `1440x900` broken YAML scroll containment and full end-of-file scrolling, oversized 30-line parse error message internal scroll containment, expanded `200px` console panel containment, compact `1280x720` viewport containment/scrollability, and normal Raw YAML mode scrolling), `StaticResourceSyntaxTest.testRawYamlEditorScrollContainmentCssRules` & cache-buster check (`?v=1.2.10`), and `AuraTestDashboardControllerTest.testIndexTemplateIncludesCacheBustingVersionsForDashboardScripts` (`?v=1.2.10`).
