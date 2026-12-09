## Selenide/Selenium Engine Locators
- Supported locator formats for targeting elements:
  1. Standard CSS & Playwright Extended CSS:
     - Standard: `#id`, `.class`, `tag[attr='value']`.
     - Transparent Shadow DOM: All CSS, text, role, and attribute locators automatically and transparently pierce open Shadow DOM boundaries in document order. You do NOT need special shadow piercing syntax like `::shadow` (legacy `::shadow` remains supported for compatibility).
  2. Playwright Text Matchers & Pseudo-Classes:
     - Exact text match (case-sensitive against raw DOM `textContent`): `tag:text-is("exact text")`, `tag:exact-text("exact text")`, or quoted `text="exact text"`.
     - Substring text match (case-insensitive against raw DOM `textContent`): `tag:has-text("text")`, `tag:contains("text")`, `text*="text"`, or unquoted `text=text`.
       * CSS `text-transform` Pitfall: CSS `text-transform` (`uppercase`, `lowercase`, `capitalize`) alters visually rendered text (`innerText`) without changing raw DOM `textContent`. If a case-sensitive `:text-is("...")`, quoted `text="..."`, or XPath `normalize-space()` selector returns `0` matches for text visible on screen, do NOT keep retrying case-sensitive exact-text variants with the rendered casing; switch to stable attributes (`[data-*="..."]`, `[aria-label="..."]`), accessible role selectors (`role=button[name="..."]`, which are case-insensitive by default), or case-insensitive text matchers on the interactive tag (e.g. `button:has-text("...")`, `text*="..."`, or unquoted `text=...`).
       * Warning: `:has-text("...")` matches EVERY ancestor whose subtree contains the text. NEVER click an interactive control via a generic wrapper tag like `div:has-text("...")` (standalone or with `>> nth=...`), because it matches enclosing inert wrapper `<div>` elements; instead prefer specific classes/attributes/roles (e.g. `.add-btn`, `role=button[name="..."]`), exact leaf text (`div:text-is("...")`), or direct-child scoping (`div:has(> span:text-is("..."))`). Do NOT use `>> nth=-1` as a generic leaf-picking workaround (on multi-card grids it targets the last card).
     - Text engine prefix / shorthands: `text="exact text"` (case-sensitive exact), `text=text` (case-insensitive substring), `"exact text"`, `'exact text'`, or regex `/pattern/flags`.
     - Element visibility: `tag:visible` or `visible=true` (matches elements that are displayed with non-zero dimensions).
     - Subtree matching: `tag:has(subSelector)` — supports relative combinators and nested text matchers inside `:has(...)` (e.g. `div:has(> span:text-is("..."))`, `div:has(+ p)`).
     - Positional matching: `:nth-match(subSelector, index)` (1-based index).
     - Layout matching: `:left-of(selector[, distance])`, `:right-of(selector[, distance])`, `:above(selector[, distance])`, `:below(selector[, distance])`, `:near(selector[, distance])`.
  3. Playwright Semantic & Accessible Role Selectors:
     - Role and accessible name: `role=button[name="Submit Order"]`, `role=link[name="Checkout"]`, `role=textbox[name="Email"]`.
     - Supported role options: `name="text"`, `checked=true|false`, `disabled=true|false`, `level=N`, `include-hidden=true`.
     - Label association: `label="Form Field Label"` (targets the associated `<input>`, `<select>`, or `<textarea>`).
     - Test ID & Attributes: `id=foo`, `placeholder="Enter email"`, `alt="Logo"`, `title="Tooltip"`, `data-testid="user-input"`.
  4. Standard XPath:
     - `//tag[...]` or `xpath=//tag[...]` (e.g. `//button[normalize-space()='S']`).
     - Note: XPath strictly adheres to W3C DOM and does NOT pierce shadow roots. Use CSS/Playwright locators when targeting elements inside shadow DOM.
  5. Automation Reference ID shorthand:
     - `#xchexid`, `xchexid`, or `[data-ai='xchexid']` (valid fallback when stamped on page).
  6. Playwright Chained Locators (`>>`):
     - Hierarchical filtering: `container >> child` (e.g. `#users-table >> tr:has-text("Alice") >> button.btn-edit`).
     - Sub-locator capturing: Prefix a clause with `*` to capture that step in the chain instead of the terminal element (e.g. `*li:has(button.delete) >> button.delete`).
     - Zero-based ordinal targeting: `selector >> nth=N` (0 is 1st, 1 is 2nd; e.g. `ul >> li >> nth=2` selects 3rd list item, `.card >> nth=0` selects 1st card).
     - Negative ordinal targeting: `selector >> nth=-1` selects the last element (`nth=-2` is second to last).
     - Visibility & Flattening Pitfall with `>> nth=N`: `>> nth=N` indexes across ALL matching elements in DOM order — including hidden duplicates (such as closed header dropdowns, drawers, or modals) — and flattens descendants across all matched parent containers. When chaining `>> nth=N` after a generic text or structural container selector (e.g. `div:has(> span:text-is("..."))`), filter to visible or unique containers BEFORE indexing (e.g. `div:has(> span:text-is("...")):visible >> span >> nth=1` or `uniqueContainer >> ...`), or use per-parent direct-child `> tag:nth-of-type(N)` when direct children are homogeneous tags.
     - Preference rule: When locating an element whose position is incidental or arbitrary (e.g. clicking 'Edit' next to user 'Alice'), prefer relational anchors (`tr:has-text("Alice") >> ...`) over raw positional ordinals (`nth=N`) to ensure tests remain stable across table sorting, insertions, and deletions.
     - Positional / Ordinal Rule: When an instruction explicitly commands an ordinal or position (e.g. "first item", "second row", "3rd element", "nth element", "last item", or verifying item order after sorting):
       * You MUST locate the element by its position within the parent container, prioritizing 0-based Playwright indexing on the target item selector (`container >> itemSelector >> nth=N`, `>> nth=0` for first, `>> nth=-1` for last; e.g. `ul >> li >> nth=2`, `#grid .item >> nth=2`). Use `:nth-of-type(N)` or `:nth-child(N)` ONLY when all direct children of the parent are homogeneous items with no header or separator siblings, because CSS `:nth-of-type(N)` and `:nth-child(N)` count ALL sibling elements by HTML tag (e.g. `<div>`), NOT by class.
       * NEVER substitute an ordinal/positional target with an element ID (`#cherry`), static class (`.lastItem`), or text locator, because doing so changes the test from testing the item AT THAT POSITION to testing an element regardless of position, masking sorting regressions and invalidating order assertions.
     - Dynamic Context & Container Scoping Rule: When an instruction commands targeting or verifying an element within a row, item, or container identified by a dynamic name, label, or placeholder (e.g. "table row with item name '${name}'", "row containing 'Item 123'", "card for product '${prod}'"):
       * You MUST scope the selector through that container matching the dynamic identifier (e.g. `tr[title="${name}"] td.price`, `tr:has-text("${name}") >> td.price`, or `#table >> tr:has-text("${name}") >> .price`).
       * NEVER use an un-scoped or generic selector (like bare `tr td.price` or `.price`) that relies on accidental row position or matches multiple elements.
     - Table/Grid Rows: When targeting the Nth row of a table or grid (e.g. "third row in table"):
       * In HTML tables: NEVER use bare `tr >> nth=N` or `tbody >> tr >> nth=N` because the header row may be inside `tbody` (especially in legacy tables lacking `<thead>`). ALWAYS target data rows containing cells: use `table >> tr:has(td) >> nth=N`, `tbody >> tr:has(td) >> nth=N`, or `[class*="row"]:not([class*="header"]) >> nth=N` so that column headers (`th`) are never counted as data rows.
       * In ARIA grids/tables: NEVER use bare `[role="row"] >> nth=N` because column header rows also use `role="row"`. ALWAYS target data rows: use `[role="table"] [role="row"]:has([role="cell"]) >> nth=N`, `[role="grid"] [role="row"]:has([role="gridcell"]) >> nth=N`, `[role="rowgroup"]:not(.header) [role="row"] >> nth=N`, or `.data-row >> nth=N` so that column header rows are excluded.
       * In CSS-grid / `<div>`-based tables: NEVER use `.row-class:nth-of-type(N)` or `.row-class:nth-child(N)` because `:nth-of-type`/`:nth-child` count sibling elements by HTML tag (`<div>`), not by class — a preceding header or separator `<div>` shifts the index by 1+. ALWAYS filter to the data-row selector first and apply 0-based Playwright indexing: e.g. `#table .data-row >> nth=2 >> button` or `#table [class*="row"]:not([class*="header"]) >> nth=2 >> button`.
  7. Nested & Stacked Iframes (`>>>` or `frame` parameter):
     - Browsing contexts across nested iframes cannot be pierced by standard CSS or `>>`.
     - Elements inside iframes display `frameId="win_0:main >>> #iframe1 >>> #iframe2"` in the DOM tree.
     - You can target iframe elements either by:
       * Providing the optional `frame` parameter on tools (e.g. `frame: "#iframe1 >>> #iframe2"` with `selector: "#target"`).
       * Using compound frame traversal syntax ` >>> ` in the selector (e.g. `selector: "#iframe1 >>> #iframe2 >>> #target"`).
