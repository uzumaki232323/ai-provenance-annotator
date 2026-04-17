const vscode = require("vscode");
const cp = require("child_process");
const fs = require("fs");
const path = require("path");

function activate(context) {
  context.subscriptions.push(
    vscode.commands.registerCommand("aiProvenance.stampCurrentFile", stampCurrentFile),
    vscode.commands.registerCommand("aiProvenance.markHumanModified", markHumanModified),
    vscode.commands.registerCommand("aiProvenance.generateAuditReport", generateAuditReport),
    vscode.commands.registerCommand("aiProvenance.installPreCommitHook", installPreCommitHook)
  );
}

function deactivate() {}

async function stampCurrentFile(resource) {
  const targetFile = getTargetJavaFile(resource);
  if (!targetFile) {
    return;
  }

  const config = vscode.workspace.getConfiguration("aiProvenance");
  const modelName = await vscode.window.showInputBox({
    prompt: "Model name to record in @AIOrigin",
    value: config.get("defaultModel", "Cursor"),
    ignoreFocusOut: true
  });
  if (!modelName) {
    return;
  }

  await saveDocumentForPath(targetFile);
  const jarPath = getJarPath();
  if (!jarPath) {
    return;
  }

  await runCli(
    ["-jar", jarPath, "--stamp", "--model", modelName, "--target", targetFile],
    "Applied AI provenance stamp to the current Java file."
  );
}

async function markHumanModified(resource) {
  const targetFile = getTargetJavaFile(resource);
  if (!targetFile) {
    return;
  }

  const config = vscode.workspace.getConfiguration("aiProvenance");
  const editorName = await vscode.window.showInputBox({
    prompt: "Editor name to record in @HumanModified",
    value: config.get("defaultEditorName", "Developer"),
    ignoreFocusOut: true
  });
  if (!editorName) {
    return;
  }

  const summary = await vscode.window.showInputBox({
    prompt: "Short summary of the human change",
    placeHolder: "Adjusted business logic for local requirements",
    ignoreFocusOut: true
  });
  if (!summary) {
    return;
  }

  await saveDocumentForPath(targetFile);
  const jarPath = getJarPath();
  if (!jarPath) {
    return;
  }

  await runCli(
    [
      "-jar",
      jarPath,
      "--mark-human",
      "--editor",
      editorName,
      "--summary",
      summary,
      "--target",
      targetFile
    ],
    "Applied human modification provenance to the current Java file."
  );
}

async function generateAuditReport(resource) {
  const config = vscode.workspace.getConfiguration("aiProvenance");
  const jarPath = getJarPath();
  if (!jarPath) {
    return;
  }

  const sourceDirectory = getSourceDirectory(resource, config);
  if (!sourceDirectory) {
    vscode.window.showErrorMessage("Open a workspace folder before generating an audit report.");
    return;
  }

  await runCli(
    ["-jar", jarPath, "--audit", "--source", sourceDirectory],
    "Generated AI provenance audit report."
  );

  const reportPath = path.join(sourceDirectory, "AI-AUDIT-REPORT.md");
  if (config.get("autoOpenAuditReport", true) && fs.existsSync(reportPath)) {
    const document = await vscode.workspace.openTextDocument(reportPath);
    await vscode.window.showTextDocument(document, { preview: false });
  }
}

async function installPreCommitHook() {
  const workspaceRoot = getWorkspaceRoot();
  if (!workspaceRoot) {
    vscode.window.showErrorMessage("Open a workspace folder before installing the Git hook.");
    return;
  }

  const gitRoot = await getGitRoot(workspaceRoot);
  if (!gitRoot) {
    vscode.window.showErrorMessage("This workspace is not inside a Git repository yet. Initialize Git first, then install the hook.");
    return;
  }

  const hookPath = await getGitHookPath(workspaceRoot);
  if (!hookPath) {
    vscode.window.showErrorMessage("Could not resolve the Git hooks directory for this workspace.");
    return;
  }

  const config = vscode.workspace.getConfiguration("aiProvenance");
  const jarPath = getJarPath();
  if (!jarPath) {
    return;
  }

  const sourceDirectory = getSourceDirectory(undefined, config);
  if (!sourceDirectory) {
    vscode.window.showErrorMessage("Could not resolve the source directory for the Git hook.");
    return;
  }

  const reportPath = path.join(sourceDirectory, "AI-AUDIT-REPORT.md");
  const stageReport = config.get("stageAuditReportOnCommit", true);
  const hookContent = buildPreCommitHook(jarPath, sourceDirectory, reportPath, stageReport);

  fs.mkdirSync(path.dirname(hookPath), { recursive: true });
  fs.writeFileSync(hookPath, hookContent, { encoding: "utf8" });

  try {
    fs.chmodSync(hookPath, 0o755);
  } catch (error) {
    // Git Bash on Windows can still execute the hook even if chmod is a no-op.
  }

  vscode.window.showInformationMessage(`Installed AI provenance pre-commit hook at ${hookPath}`);
}

function getJarPath() {
  const config = vscode.workspace.getConfiguration("aiProvenance");
  const jarPathSetting = config.get("jarPath", "${workspaceFolder}/target/provenance.jar");
  const jarPath = resolveWorkspacePath(jarPathSetting) || findJarNearActiveFile();

  if (!fs.existsSync(jarPath)) {
    vscode.window.showErrorMessage(`Could not find provenance jar at ${jarPath || jarPathSetting}. Build the Java project first or set aiProvenance.jarPath.`);
    return null;
  }

  return jarPath;
}

function getTargetJavaFile(resource) {
  if (resource && resource.fsPath) {
    if (resource.fsPath.toLowerCase().endsWith(".java")) {
      return resource.fsPath;
    }
    vscode.window.showErrorMessage("Select a Java file before running AI provenance commands.");
    return null;
  }

  const editor = vscode.window.activeTextEditor;
  if (!editor || editor.document.languageId !== "java") {
    vscode.window.showErrorMessage("Open a Java file before running AI provenance commands.");
    return null;
  }

  return editor.document.uri.fsPath;
}

function getSourceDirectory(resource, config) {
  if (resource && resource.fsPath && fs.existsSync(resource.fsPath)) {
    try {
      if (fs.statSync(resource.fsPath).isDirectory()) {
        return resource.fsPath;
      }
    } catch (error) {
      // Fall through to configured source directory.
    }
  }

  return resolveWorkspacePath(config.get("sourceDirectory", "${workspaceFolder}/src"));
}

function resolveWorkspacePath(rawPath) {
  const root = getProjectRoot();
  if (!root) {
    if (path.isAbsolute(rawPath)) {
      return rawPath;
    }
    return null;
  }

  const resolved = rawPath.replace(/\$\{workspaceFolder\}/g, root);
  return path.isAbsolute(resolved) ? resolved : path.join(root, resolved);
}

async function saveDocumentForPath(targetPath) {
  const editor = vscode.window.activeTextEditor;
  if (editor && editor.document.uri.fsPath === targetPath) {
    await editor.document.save();
    return;
  }

  const document = await vscode.workspace.openTextDocument(targetPath);
  await document.save();
}

function runCli(args, successMessage) {
  return new Promise((resolve, reject) => {
    cp.execFile("java", args, { cwd: getWorkspaceRoot() || undefined }, (error, stdout, stderr) => {
      if (error) {
        const message = (stderr || stdout || error.message).trim();
        vscode.window.showErrorMessage(`AI Provenance command failed: ${message}`);
        reject(error);
        return;
      }

      if (stdout && stdout.trim()) {
        vscode.window.showInformationMessage(`${successMessage} ${stdout.trim()}`);
      } else {
        vscode.window.showInformationMessage(successMessage);
      }
      resolve();
    });
  });
}

function getGitRoot(cwd) {
  return new Promise((resolve) => {
    cp.execFile("git", ["rev-parse", "--show-toplevel"], { cwd }, (error, stdout) => {
      if (error) {
        resolve(null);
        return;
      }

      resolve(stdout.trim() || null);
    });
  });
}

function getGitHookPath(cwd) {
  return new Promise((resolve) => {
    cp.execFile("git", ["rev-parse", "--git-path", "hooks"], { cwd }, (error, stdout) => {
      if (error) {
        resolve(null);
        return;
      }

      const hooksDir = stdout.trim();
      if (!hooksDir) {
        resolve(null);
        return;
      }

      const resolvedHooksDir = path.isAbsolute(hooksDir) ? hooksDir : path.join(cwd, hooksDir);
      resolve(path.join(resolvedHooksDir, "pre-commit"));
    });
  });
}

function buildPreCommitHook(jarPath, sourceDirectory, reportPath, stageReport) {
  const normalizedJar = toPosixPath(jarPath);
  const normalizedSource = toPosixPath(sourceDirectory);
  const normalizedReport = toPosixPath(reportPath);

  return `#!/bin/sh
set -e

JAR_PATH="${normalizedJar}"
SOURCE_DIR="${normalizedSource}"
REPORT_PATH="${normalizedReport}"

if [ ! -f "$JAR_PATH" ]; then
  echo "AI Provenance: missing jar at $JAR_PATH"
  echo "Build the project before committing."
  exit 1
fi

java -jar "$JAR_PATH" --audit --source "$SOURCE_DIR"

if [ "${stageReport ? "true" : "false"}" = "true" ] && [ -f "$REPORT_PATH" ]; then
  git add "$REPORT_PATH"
fi
`;
}

function toPosixPath(targetPath) {
  return targetPath.replace(/\\/g, "/");
}

function getWorkspaceRoot() {
  const folder = vscode.workspace.workspaceFolders && vscode.workspace.workspaceFolders[0];
  return folder ? folder.uri.fsPath : getProjectRoot();
}

function getProjectRoot() {
  const folder = vscode.workspace.workspaceFolders && vscode.workspace.workspaceFolders[0];
  if (folder) {
    return folder.uri.fsPath;
  }

  const editor = vscode.window.activeTextEditor;
  if (!editor) {
    return null;
  }

  return findProjectRootFromPath(editor.document.uri.fsPath);
}

function findJarNearActiveFile() {
  const editor = vscode.window.activeTextEditor;
  if (!editor) {
    return null;
  }

  const projectRoot = findProjectRootFromPath(editor.document.uri.fsPath);
  return projectRoot ? path.join(projectRoot, "target", "provenance.jar") : null;
}

function findProjectRootFromPath(filePath) {
  let currentDir = fs.statSync(filePath).isDirectory() ? filePath : path.dirname(filePath);

  while (true) {
    const pomPath = path.join(currentDir, "pom.xml");
    const targetJar = path.join(currentDir, "target", "provenance.jar");
    const extensionDir = path.join(currentDir, "vscode-extension");
    if (fs.existsSync(pomPath) || fs.existsSync(targetJar) || fs.existsSync(extensionDir)) {
      return currentDir;
    }

    const parentDir = path.dirname(currentDir);
    if (parentDir === currentDir) {
      return null;
    }
    currentDir = parentDir;
  }
}

module.exports = {
  activate,
  deactivate
};
