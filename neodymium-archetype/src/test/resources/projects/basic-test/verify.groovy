File projectDir = new File(basedir, "project/my-test-suite")
if (!projectDir.exists()) {
    projectDir = basedir
}

File gitignore = new File(projectDir, ".gitignore")
assert gitignore.exists() : ".gitignore must exist in generated project"

File rawGitignore = new File(projectDir, "gitignore")
assert !rawGitignore.exists() : "Temporary gitignore file must have been renamed to .gitignore"

File tokenGitignore = new File(projectDir, "__gitignore__")
assert !tokenGitignore.exists() : "__gitignore__ token file must not exist in generated project"

File runScript = new File(projectDir, "run-neodymium.sh")
assert runScript.exists() : "run-neodymium.sh must exist"
assert runScript.canExecute() : "run-neodymium.sh must be executable"

File generatedPom = new File(projectDir, "pom.xml")
assert generatedPom.exists() : "pom.xml must exist in generated project"
String pomText = generatedPom.getText("UTF-8")
assert pomText.contains("<maven.build.timestamp.format>yyyyMMdd_HHmmss</maven.build.timestamp.format>") : "Generated pom.xml must configure maven.build.timestamp.format"
assert pomText.contains("<neodymium.defaultRunId>run_\${maven.build.timestamp}</neodymium.defaultRunId>") : "Generated pom.xml must configure neodymium.defaultRunId"
assert pomText.contains("<surefire.forkNumber>\${surefire.forkNumber}</surefire.forkNumber>") : "Generated pom.xml must forward surefire.forkNumber"

File agentsSkill = new File(projectDir, ".agents/skills/neodymium-test-authoring/SKILL.md")
assert agentsSkill.exists() : ".agents/skills/neodymium-test-authoring/SKILL.md must exist in generated project"
String skillText = agentsSkill.getText("UTF-8")
assert skillText.contains("\${neodymium.url}") : "SKILL.md must preserve literal \${neodymium.url} placeholder"
assert skillText.contains("\${var}") : "SKILL.md must preserve literal \${var} placeholder"

File claudeSkill = new File(projectDir, ".claude/skills/neodymium-test-authoring/SKILL.md")
assert claudeSkill.exists() : ".claude/skills/neodymium-test-authoring/SKILL.md must exist in generated project"

File cursorRule = new File(projectDir, ".cursor/rules/neodymium-tests.mdc")
assert cursorRule.exists() : ".cursor/rules/neodymium-tests.mdc must exist in generated project"

File copilotInstructions = new File(projectDir, ".github/copilot-instructions.md")
assert copilotInstructions.exists() : ".github/copilot-instructions.md must exist in generated project"

File agentsMd = new File(projectDir, "AGENTS.md")
assert agentsMd.exists() : "AGENTS.md must exist in generated project"
assert agentsMd.getText("UTF-8").contains("\${neodymium.url}") : "AGENTS.md must preserve literal \${neodymium.url} placeholder"

File claudeMd = new File(projectDir, "CLAUDE.md")
assert claudeMd.exists() : "CLAUDE.md must exist in generated project"
assert claudeMd.getText("UTF-8").contains("@AGENTS.md") : "CLAUDE.md must reference @AGENTS.md"


