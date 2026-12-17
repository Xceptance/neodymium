# Repository Instructions

Read and follow `AGENTS.md` for project conventions and verification commands.

Before creating, editing, reviewing, or debugging any YAML playbook, `.steps` fragment under `src/test/resources/tests/`, or inline YAML block inside a programmatic Java test (`AiSession.execute(...)`), read and follow `.agents/skills/neodymium-test-authoring/SKILL.md`.

## Key Guardrails

- **Secrets & URLs:** Never commit `config/credentials.properties`, `dev-*.properties`, or `temp-*.properties`, and never hardcode credentials in YAML `data:` or Java test code. Parameterize URLs via `${neodymium.url}` (or SUT-specific property keys / dataset `url` fields when testing multiple SUTs).
- **Reserved `(hint: ...)` Directive:** Never write natural-language notes inside `(hint: ...)`. It is a reserved CSS/Selenide selector directive that skips initial DOM extraction.
- **Unquoted Chrome vs. Quoted Data:** Prefer unquoted semantic descriptions for UI chrome, navigation links, breadcrumbs, and buttons; reserve quoted `'${var}'` for test inputs, runtime stored values, and exact copy under test.
- **Shared Fragment Blast Radius:** Companion `.json` recordings are keyed on step wording/hash. Whenever you edit a shared `.steps` fragment, search for all `_include` consumers, report all affected playbooks/datasets, and re-record/verify them.
