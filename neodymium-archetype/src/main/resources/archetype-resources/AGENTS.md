# Project Agent Instructions

This repository is a **Neodymium** test automation suite supporting natural-language YAML playbooks (`.yaml`/`.yml`) and reusable `.steps` fragments under `src/test/resources/tests/`, programmatic Java AI tests (`@AiPlaybook(AiPlaybook.PROGRAMMATIC)` / `AiSession.execute(...)`), and classic Neodymium/Selenide Java tests (`@NeodymiumTest`).

## Mandatory Skill Rule

Before creating, editing, reviewing, or debugging any YAML playbook (`.yaml`/`.yml`), reusable fragment (`.steps`) under `src/test/resources/tests/`, or inline YAML block inside a programmatic Java test (`AiSession.execute(...)`), you **MUST** read and follow:

- `.agents/skills/neodymium-test-authoring/SKILL.md`

## Key Guardrails

- **Secrets & URLs:** Never commit `config/credentials.properties`, `dev-*.properties`, or `temp-*.properties`, and never hardcode credentials in YAML `data:` or Java test methods. Parameterize base URLs via `${neodymium.url}` (or SUT-specific property keys / dataset `url` fields when testing multiple SUTs), and document credential placeholders in `config/credentials.properties.template`.
- **Reserved `(hint: ...)` Directive:** Never write natural-language notes inside `(hint: ...)`. It is a reserved CSS/Selenide selector directive that skips initial DOM extraction.
- **Unquoted Chrome vs. Quoted Data:** Prefer unquoted semantic descriptions for UI chrome, navigation links, breadcrumbs, and buttons; reserve quoted `'${var}'` for test inputs, runtime stored values, and exact copy under test.
- **Shared Fragment Blast Radius:** Companion `.json` recordings are keyed on step wording/hash. Whenever you edit a shared `.steps` fragment, search for all `_include` consumers, report all affected playbooks/datasets, and re-record/verify them.

## Verification Commands

Use `-Dtest=<TestClass>` for per-playbook JUnit runners (or `-Dneodymium.testFileFilter=<PlaybookName>` for multi-playbook/folder runners). Optionally append `-Dneodymium.testIdFilter=<TestId>` to target a single dataset:

```bash
# 1. Pre-flight Linter (fast, no browser)
mvn test -Dtest=<TestClass> -Dneodymium.ai.executionMode=LINTER_ONLY -Dneodymium.ai.linter.enabled=true

# 2. Re-record changed playbooks with live LLM
mvn test -Dtest=<TestClass> -Dneodymium.ai.executionMode=FORCE_RECORDING

# 3. Verify deterministic zero-LLM replay
mvn test -Dtest=<TestClass> -Dneodymium.ai.executionMode=REPLAY_STRICT
```

## Project-Specific Conventions

- **Starter Showcase Layout:** The initial archetype project provides showcase Posters Demo Store playbooks under `src/test/resources/tests/`, shared fragments under `src/test/resources/tests/fragments/`, and paired JUnit 5 `@AiPlaybook` runners under `src/test/java/.../tests/`.
- **Multi-SUT & Mixed Suites:** To organize multiple SUTs in this repository, group playbooks and per-SUT `fragments/` under `src/test/resources/tests/<sut>/` and runners/page helpers under `src/test/java/.../<sut>/`, and configure per-SUT URLs via dedicated property keys (e.g., `${<sut>.url}`), `-Dneodymium.url=...`, or per-dataset `url` fields.
- *(Add project-specific URLs, test data conventions, custom runners, and CI notes here as your suite grows.)*
