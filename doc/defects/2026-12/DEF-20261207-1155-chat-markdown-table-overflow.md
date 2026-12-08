# [DEF-20261207-1155] AI Assistant Markdown Tables Overflow Chat Message Bubble and Trigger Panel-Wide Horizontal Scroll

- **Status:** `Resolved`
- **Opened:** 2026-12-07 11:39
- **Closed:** 2026-12-07 11:55
- **Component:** `aura-manager` (`dashboard-chat.js`, `dashboard-styles.css`, `index.html`)
- **Scope:** `UI/Chat`
- **Issue:** GitLab #169
- **Symptom:**
  When the AI Assistant replies with a wide Markdown table (for example containing inline code file paths such as `tests/posters_registration.yaml`), the rendered `<table>` overflows horizontally past `.chat-message.message-ai` (measured `+335.05px` beyond the bubble right border and `+260.16px` beyond `#chatMessages` on a `671.16px`-wide table), gets clipped at the panel edge/vertical scrollbar, and introduces a horizontal scrollbar across the entire `#chatMessages` container.
- **Root Cause:**
  1. `buildMarkdownFragment` in `dashboard-chat.js` appended `<table>` elements directly into the fragment without a horizontally scrollable wrapper container.
  2. `dashboard-styles.css` lacked flex/width containment (`min-width: 0`) on `.chat-message` and `.chat-message .text`, lacked `overflow-x: hidden` on `.chat-messages` and `.aura-chat-overlay-card .chat-messages`, lacked `max-width: 100%` containment on `.chat-markdown pre` and `.chat-markdown blockquote`, and lacked a scoped `.chat-markdown .chat-table-wrapper` scroll rule (`max-width: 100%; overflow-x: auto;`).
- **Detection Gap ("What did we miss?"):**
  Existing Node unit tests (`DashboardChatJsTest`) only asserted that `TABLE` existed in the parsed fragment with expected cell text, and no CSS layout contract or browser UI test verified bounding-box containment or horizontal scroll scoping inside `#auraChatOverlay`.
- **Resolution:**
  1. Wrapped Markdown-rendered `<table>` elements in `<div class="chat-table-wrapper">` inside `buildMarkdownFragment` in `dashboard-chat.js` (covering both top-level tables and tables inside blockquotes).
  2. Added flex/width containment (`min-width: 0`, `max-width: 100%`, `overflow-wrap: break-word`), `overflow-x: hidden` on `.chat-messages` containers, `max-width: 100%` (and `min-width: 0` on blockquotes) for `.chat-markdown pre` and `.chat-markdown blockquote`, and scoped `.chat-markdown .chat-table-wrapper` horizontal scroll rules in `dashboard-styles.css`.
  3. Bumped static asset cache busters for `dashboard-styles.css` and `dashboard-chat.js` to `?v=1.2.9` in `index.html`.
- **Safety Net Added:**
  - `aura-manager`: `DashboardChatJsTest` (verifying `.chat-table-wrapper` wrapping for standard, wide-cell, and blockquote-nested tables), `AuraTestDashboardControllerTest` & `StaticResourceSyntaxTest` (verifying `?v=1.2.9` cache busters and CSS containment rules), and `AuraManagerChatLayoutUiTest` (verifying in headless Chrome that wide tables scroll within `.chat-table-wrapper`, narrow tables do not trigger scrollbars, and blockquote-nested tables and `<pre>` blocks stay contained within `.chat-message.message-ai` with zero `#chatMessages` horizontal overflow).
