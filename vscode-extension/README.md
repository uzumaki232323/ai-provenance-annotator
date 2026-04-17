# AI Provenance Annotator for VS Code

This extension is the VS Code adapter for the Java-based `ai-provenance-annotator` engine in this repository.

## Commands

- `AI Provenance: Stamp Current Java File`
- `AI Provenance: Mark Current File Human Modified`
- `AI Provenance: Generate Audit Report`
- `AI Provenance: Install Git Pre-Commit Hook`

## Expected workflow

1. Build the Java jar in the workspace root so `target/provenance.jar` exists.
2. Open a Java file in VS Code.
3. Run the stamp command after AI-generated code is accepted.
4. Run the human-modified command after a developer changes stamped code.
5. Run the audit command before or during commit flow to generate `AI-AUDIT-REPORT.md`.
6. Run the hook installer once the workspace is in a Git repository so every commit refreshes the audit report.

## Settings

- `aiProvenance.jarPath`
- `aiProvenance.sourceDirectory`
- `aiProvenance.defaultModel`
- `aiProvenance.defaultEditorName`
- `aiProvenance.autoOpenAuditReport`
- `aiProvenance.stageAuditReportOnCommit`

## Git hook behavior

The installed `pre-commit` hook:

1. Runs `java -jar ... --audit --source ...`
2. Regenerates `AI-AUDIT-REPORT.md`
3. Optionally stages the report with `git add`

If the workspace is not inside a Git repository yet, the extension will ask you to initialize Git first.
