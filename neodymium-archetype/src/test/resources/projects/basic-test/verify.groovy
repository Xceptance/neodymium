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


