---
name: neodymium-test-authoring
description: >-
  Write, refactor, review, and stabilize Neodymium AI YAML playbooks, datasets,
  reusable step fragments, and inline YAML blocks inside programmatic Java tests.
  Use automatically whenever creating, editing, reviewing, or debugging test
  playbooks, fragments under src/test/resources/tests/, or AiSession.execute(...)
  YAML blocks.
---

# Neodymium AI Playbook Authoring & Stabilization

Follow these rules whenever creating, editing, reviewing, or debugging Neodymium AI YAML playbooks (`.yaml`/`.yml`), datasets, reusable fragments (`.steps`) under `src/test/resources/tests/` (flat or multi-SUT/area subdirectories), or inline YAML blocks inside programmatic Java tests (`@AiPlaybook(AiPlaybook.PROGRAMMATIC)` / `AiSession.execute(...)`).

---

## 1. Step Structure: Flat Steps vs. Hierarchical Turn Groups

- **One atomic action per flat step across UI transitions.** Split opening a menu, modal, toolbar, or dialog from interacting inside it (e.g., open account menu -> click link; open search toolbar -> enter term and submit).
- **Use hierarchical turn groups (`Header:` + indented `  - ...` substeps) for multi-field forms and tightly coupled same-container sequences.**
  - Best for: login forms, address/profile forms, child/entry forms, search input + submit, or capturing a runtime value before clicking inside the same card.
  - Neodymium executes a turn group in one cohesive LLM loop (with auto-scaled turn and token budgets) while replaying and self-healing each child substep individually.
  - Never write multi-field mutations as unstructured one-liners (which causes skipped fields and step token-budget overruns).
- **Keep every child substep atomic.** Never combine multiple actions in a single bullet (never write `  - Enter '${x}' and click save.`).
- **Confirmation dialogs (deterministic vs. conditional cleanup):**
  - **Deterministic `steps:`:** Always split destructive actions into **two separate flat steps** (click remove -> click confirm in the deletion confirmation dialog).
  - **Conditional 0-to-N cleanup in `before:` / `after:` (explicit exception to one-click-per-line):** Keep `"If any ..., remove all/each ... and confirm each deletion in the confirmation dialog."` in a single conditional step so it cleanly handles 0, 1, or N leftover items without failing when nothing needs cleanup.
- **No standalone locating/scoping steps** (never write `Locate the first product card.` followed by `Click it.`). Scope inline or use a `Header:` turn group.
- **No dangling pronouns across flat steps.** Words like `it`, `that`, or `its` are only valid inside indented substeps referring to their immediate parent `Header:`.
- **Never mix an interactive action and an assertion in one flat step**, and never hide navigation clicks inside a `Verify ...` step.
- **Keep read-only verification steps cohesive (~3-6 related checks on one page/container per step).** Split large forms or pages into thematic verification steps.

---

## 2. Target Specificity, Naming & Disambiguation

- **Scope generic controls by container/section or relational anchor.** Never write unscoped `the button`, `the link`, or disjunctive targets like `link or button`.
- **Unquoted semantic descriptions vs. quoted strings:**

  | What is being checked / targeted | Recommended Style | Example |
  | :--- | :--- | :--- |
  | **UI chrome, nav links, breadcrumbs, buttons, back links** | **Unquoted semantic description** (name specific item + container) | `Verify that the breadcrumbs include the Customer Service and Orders items.` / `Click the in-page back link to Customer Service.` |
  | **Test data & runtime values** (form inputs, saved profile/address fields, stored titles) | **Quoted `${var}`** | `Verify that child '${childName}' with birthday '${expectedBirthday}' is displayed in the children list.` |
  | **Exact copy under test** (SEO `<title>`, legal/brand copy, specific toast/error text) | **Quoted `${var}`** (exact or `containing`) | `Verify that the page title equals '${expectedTitle}'.` |

  - **Why unquoted semantic phrasing works better for UI chrome:** During recording, the agent maps unquoted English concepts onto the active locale and saves concrete assertions into the companion `.json` file, keeping `REPLAY_STRICT` deterministic while avoiding translation-table boilerplate in `data:`, preventing `LABEL_DIVERGENCE`, and improving `REPLAY_WITH_HEALING`.
  - **Avoid overly generic wording:** Phrasing like `"displays breadcrumbs"` only checks container visibility. Name the specific semantic items without quotes (e.g., *the Customer Service and Orders breadcrumb items*).
  - **Use `containing` when asserting an exact quoted string** that appears inside extra framing text.
- **Anchor waits on unique interactive elements, not generic container roles.** Hidden drawers/flyouts frequently share `role="dialog"`, and headers/footers may share generic inputs (`input[name="email"]`). Put the specific inner controls as the subject:
  - Example: `Wait until the email and password input fields inside the login dialog are displayed.` / `Wait until the email and password input fields inside the login dialog are no longer displayed.`

---

## 3. Assertions & Verification Oracles

- **Replace vague or subjective checks** (`page is loaded`, `structure is visible`, `wishlist is empty`, `looks good`) with concrete DOM targets (heading, section container, empty-state message + zero product tiles, specific form fields, or minimum link counts).
- **Assert positively what IS rendered; never write negative disclaimers for omitted fields.** Split composite test data into granular fields and assert only the fields actually displayed in the UI.
- **Never assert CSS/SVG separators or layout punctuation as literal DOM text.** Assert individual breadcrumb items (never `'Section > Subsection'`).
- **Be precise about input vs. rendered display formatting.** Whenever the UI normalizes or reformats entered values (for example, zero-padded date inputs vs. locale-unpadded display dates, raw phone numbers vs. formatted numbers with country prefixes, or localized currencies), separate input keys from expected-display keys in `data:` (e.g., `birthday` vs. `expectedBirthday`) or assert a stable substring with `containing`.
- **Verify absence using an identifier guaranteed unique across records** in the dataset (e.g., street address or SKU rather than a person/display name that multiple entries might share).
- **Verify evergreen structure**, not temporary promotional banners or seasonal CMS copy.
- **No passive capability wording (`AMBIGUOUS_AFFORDANCE`).** Write imperative actions (`Click ...`) or declarative state assertions (`Verify that ... displays ...`), never `"There is a card that allows editing..."`.

---

## 4. Neodymium Modality Tags & Directives

- **NEVER put natural-language notes inside `(hint: ...)`:**
  - `(hint: ...)` is a reserved **CSS/Selenide selector directive** (`ContextLevel.HINT`) that skips DOM extraction on Turn 1 and passes the hint text as a raw selector.
  - Only use `(hint: <selector>)` for a real selector.
  - When capturing dynamic runtime values before clicking, use an explicit substep **before** the click inside a turn group:
    ```yaml
    Add the first product from the '${searchTerm}' search results to the wishlist:
      - Store the product title of the first product tile as 'wishlistProduct1'.
      - Click the wishlist heart icon on the first product tile.
    ```
- **Use only canonical Neodymium tags:** `(visual)`, `(visual: full)`, `(layout)`, `(hint: <selector>)`, `(no-replay)`, `(optional)`, `(bug)`. Never invent tags like `(screenshot)` or `(fullpage)`.
- **Apply visual tags ONLY to visual/layout assertions:**
  - Use `(visual)` for viewport-local colors, icons, or alignment checks, and `(visual: full)` for full-page or below-the-fold layout checks.
  - Never tag interactive actions or standard DOM text/presence assertions with `(visual)`.
  - Prefer semantic DOM terms (`search button`, `account button`, `footer section contains links ...`) over visual words like `"icons"` or `"at the bottom"` when DOM verification is intended.
- **Never instruct raw JavaScript execution** (`EXPLICIT_SCRIPT_INTERACTION`). Always phrase steps as user interactions.

---

## 5. User Journey Fidelity, Lifecycle & Overlays

- **Use real UI navigation inside `steps:` (`JOURNEY_FIDELITY_VIOLATION`).** Reserve `Navigate to ${neodymium.url}/...` for initial entry (typically via a shared entry fragment). Mid-scenario navigation must use UI controls (menus, header logo, in-page back links, browser back, or `Reload the page.`).
- **Direct `Navigate to` in `after:` teardown is acceptable** (even when flagged by `LINTER_ONLY`) so cleanup runs reliably regardless of where `steps:` stopped.
- **HTTP Basic Auth belongs only in the explicit entry step** where credentials are specified in the instruction.
- **Handle blocking overlays immediately after entry (and after cross-domain transitions):** promotional popups, cookie consent banners, and location popups, always using complete conditional clauses (`If <condition>, <explicit action>.` — never incomplete branches).
- **Keep mutating tests idempotent** with `before:` / `after:` cleanup that restores modified account or session state.

---

## 6. Data, Secrets, Localization & Shared Fragments

- **Never hardcode URLs, credentials, or volatile execution-time values.** Use `${neodymium.url}` (or SUT-specific URL properties / dataset `url` fields in multi-SUT suites), credential placeholders stored in gitignored `config/credentials.properties` (documented in `config/credentials.properties.template`), and runtime `store` variables (`'${varName}'`). Never hardcode credentials in YAML `data:` or Java test code.
- **Keep step text in one consistent language (English).** Use unquoted semantic phrasing for UI chrome/navigation, and reserve `data:` localization keys for test inputs, locale-formatted data (dates, salutations, addresses), and exact copy assertions (e.g., `expectedTitle`).
- **Handle locale-optional fields cleanly** with empty string defaults (`""`) and a conditional substep:
  `If the state field is present and '${state}' is non-empty, select or enter '${state}' in the state field.`
- **Reuse shared `.steps` fragments** (e.g., under `src/test/resources/tests/fragments/` or per-area/SUT `fragments/` folders) via relative `_include:` paths with explicit `variables:` declarations.
- **Recording invalidation / blast-radius rule:** Companion `.json` recordings are keyed on step wording/hash. Editing any step — or modifying any shared `.steps` fragment — invalidates recorded `.json` steps in **every playbook that includes it**. Before or after editing a fragment, search for all `_include` consumers, list all affected playbooks/datasets, and re-record and verify them.

---

## 7. Mandatory Verification Workflow

Before finishing any playbook or fragment change (use `-Dtest=<TestClass>` for per-playbook JUnit runners, or `-Dneodymium.testFileFilter=<PlaybookName>` for multi-playbook/folder runners; optionally append `-Dneodymium.testIdFilter=<TestId>` to target a single dataset):

1. **Static YAML & placeholder check:** Validate YAML syntax and confirm every `${var}` referenced in `before:`, `steps:`, `after:`, and included fragments is defined in every `data:` entry or config property.
2. **Run the Pre-flight Linter (no browser):**
   ```bash
   mvn test -Dtest=<TestClass> -Dneodymium.ai.executionMode=LINTER_ONLY -Dneodymium.ai.linter.enabled=true
   # Or, with a multi-playbook runner:
   # mvn test -Dneodymium.testFileFilter=<PlaybookName> -Dneodymium.ai.executionMode=LINTER_ONLY -Dneodymium.ai.linter.enabled=true
   ```
   Resolve all genuine findings in `before:` and `steps:` (intentional `Navigate to` in `after:` teardown is an accepted exception).
3. **Re-record affected playbooks** whenever step wording or an included fragment changed (optionally add `-Dneodymium.testIdFilter=<TestId>` to scope to a single dataset):
   ```bash
   mvn test -Dtest=<TestClass> -Dneodymium.ai.executionMode=FORCE_RECORDING
   # Or, with a multi-playbook runner:
   # mvn test -Dneodymium.testFileFilter=<PlaybookName> -Dneodymium.ai.executionMode=FORCE_RECORDING
   ```
   Inspect any post-flight telemetry findings (`EMPIRICAL_MULTI_ACTION`, `LABEL_DIVERGENCE`, `HIGH_AGENT_FRICTION`).
4. **Verify deterministic zero-LLM replay** (optionally add `-Dneodymium.testIdFilter=<TestId>` to scope to a single dataset):
   ```bash
   mvn test -Dtest=<TestClass> -Dneodymium.ai.executionMode=REPLAY_STRICT
   # Or, with a multi-playbook runner:
   # mvn test -Dneodymium.testFileFilter=<PlaybookName> -Dneodymium.ai.executionMode=REPLAY_STRICT
   ```
