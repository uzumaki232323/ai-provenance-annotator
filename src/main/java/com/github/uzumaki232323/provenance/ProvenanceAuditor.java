package com.github.uzumaki232323.provenance;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.DecimalFormat;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;

import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.NodeList;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.expr.AnnotationExpr;
import com.github.javaparser.ast.expr.MemberValuePair;
import com.github.uzumaki232323.provenance.annotations.AIOrigin;
import com.github.uzumaki232323.provenance.annotations.HumanModified;

public class ProvenanceAuditor {

    public List<AuditResult> auditMethodResults(Path sourceDirectory) throws IOException {
        List<AuditResult> results = new ArrayList<>();
        StaticJavaParser.getParserConfiguration()
                .setLanguageLevel(ParserConfiguration.LanguageLevel.BLEEDING_EDGE);

        try (Stream<Path> paths = Files.walk(sourceDirectory)) {
            for (Path javaFile : paths.filter(path -> path.toString().endsWith(".java"))
                    .sorted(Comparator.naturalOrder())
                    .toList()) {
                CompilationUnit compilationUnit = StaticJavaParser.parse(javaFile);
                List<MethodDeclaration> methods = compilationUnit.findAll(MethodDeclaration.class);

                for (MethodDeclaration method : methods) {
                    boolean aiGenerated = hasAnnotation(method, AIOrigin.class.getSimpleName(), AIOrigin.class.getName());
                    boolean humanModified = hasAnnotation(method, HumanModified.class.getSimpleName(), HumanModified.class.getName());
                    String agentName = extractAnnotationValue(method, AIOrigin.class.getSimpleName(), "modelName")
                            .orElse(aiGenerated ? "Unknown AI Model" : "Human");

                    results.add(new AuditResult(
                            sourceDirectory.relativize(javaFile).toString(),
                            method.getNameAsString(),
                            agentName,
                            aiGenerated,
                            humanModified));
                }
            }
        }

        return results;
    }

    public AuditReport auditDirectory(Path sourceDirectory) throws IOException {
        List<FileAudit> fileAudits = new ArrayList<>();
        int totalMethods = 0;
        int aiAnnotatedMethods = 0;
        int humanModifiedMethods = 0;
        StaticJavaParser.getParserConfiguration()
                .setLanguageLevel(ParserConfiguration.LanguageLevel.BLEEDING_EDGE);

        try (Stream<Path> paths = Files.walk(sourceDirectory)) {
            for (Path javaFile : paths.filter(path -> path.toString().endsWith(".java"))
                    .sorted(Comparator.naturalOrder())
                    .toList()) {
                CompilationUnit compilationUnit = StaticJavaParser.parse(javaFile);
                List<MethodDeclaration> methods = compilationUnit.findAll(MethodDeclaration.class);

                int fileAiCount = 0;
                int fileHumanCount = 0;
                for (MethodDeclaration method : methods) {
                    if (hasAnnotation(method, AIOrigin.class.getSimpleName(), AIOrigin.class.getName())) {
                        fileAiCount++;
                    }
                    if (hasAnnotation(method, HumanModified.class.getSimpleName(), HumanModified.class.getName())) {
                        fileHumanCount++;
                    }
                }

                totalMethods += methods.size();
                aiAnnotatedMethods += fileAiCount;
                humanModifiedMethods += fileHumanCount;
                fileAudits.add(new FileAudit(sourceDirectory.relativize(javaFile), methods.size(), fileAiCount, fileHumanCount));
            }
        }

        return new AuditReport(sourceDirectory, totalMethods, aiAnnotatedMethods, humanModifiedMethods, fileAudits);
    }

    public Path generateMarkdownReport(Path sourceDirectory) throws IOException {
        return generateMarkdownReport(sourceDirectory, sourceDirectory.resolve("AI-AUDIT-REPORT.md"));
    }

    public Path generateMarkdownReport(Path sourceDirectory, Path reportFile) throws IOException {
        List<AuditResult> results = auditMethodResults(sourceDirectory);
        generateMarkdownReport(results, reportFile.toString());
        return reportFile;
    }

    public void generateMarkdownReport(List<AuditResult> results, String outputPath) throws IOException {
        StringBuilder md = new StringBuilder();

        md.append("# 🤖 AI Provenance Audit Report").append(System.lineSeparator()).append(System.lineSeparator());
        md.append("Generated on: ").append(LocalDate.now()).append(System.lineSeparator()).append(System.lineSeparator());

        long totalMethods = results.size();
        long aiGenerated = results.stream().filter(AuditResult::isAiGenerated).count();
        long humanModified = results.stream().filter(AuditResult::isHumanModified).count();
        double aiPercent = totalMethods == 0 ? 0.0d : (aiGenerated * 100.0d / totalMethods);

        md.append("## 📈 Project Metrics").append(System.lineSeparator());
        md.append("- **Total Methods Audited:** ").append(totalMethods).append(System.lineSeparator());
        md.append("- **AI-Generated Content:** ").append(String.format(Locale.US, "%.2f%%", aiPercent)).append(System.lineSeparator());
        md.append("- **Human Interventions:** ").append(humanModified).append(System.lineSeparator()).append(System.lineSeparator());

        md.append("## 🔍 Detailed Breakdown").append(System.lineSeparator());
        md.append("| File Name | Method Name | Origin Agent | Status |").append(System.lineSeparator());
        md.append("| :--- | :--- | :--- | :--- |").append(System.lineSeparator());

        for (AuditResult res : results) {
            String status = res.isHumanModified() ? "⚠️ Modified" : (res.isAiGenerated() ? "✅ Pure AI" : "👤 Human");
            md.append(String.format(
                    Locale.US,
                    "| %s | `%s()` | %s | %s |%n",
                    res.getFileName(),
                    res.getMethodName(),
                    res.getAgentName(),
                    status));
        }

        md.append(System.lineSeparator())
                .append("---").append(System.lineSeparator())
                .append("*Report generated by [uzumaki232323/ai-provenance-annotator]")
                .append("(https://github.com/uzumaki232323/ai-provenance-annotator)* 🍥");

        Files.writeString(Path.of(outputPath), md.toString());
    }

    private boolean hasAnnotation(MethodDeclaration method, String simpleName, String fullyQualifiedName) {
        return method.getAnnotations().stream()
                .map(annotation -> annotation.getNameAsString())
                .anyMatch(name -> name.equals(simpleName) || name.equals(fullyQualifiedName));
    }

    private Optional<String> extractAnnotationValue(MethodDeclaration method, String annotationName, String memberName) {
        return method.getAnnotations().stream()
                .filter(annotation -> annotation.getNameAsString().equals(annotationName)
                        || annotation.getNameAsString().equals(AIOrigin.class.getName()))
                .findFirst()
                .flatMap(annotation -> extractMemberValue(annotation, memberName));
    }

    private Optional<String> extractMemberValue(AnnotationExpr annotation, String memberName) {
        if (!annotation.isNormalAnnotationExpr()) {
            return Optional.empty();
        }

        NodeList<MemberValuePair> pairs = annotation.asNormalAnnotationExpr().getPairs();
        return pairs.stream()
                .filter(pair -> pair.getNameAsString().equals(memberName))
                .findFirst()
                .map(pair -> pair.getValue().isStringLiteralExpr()
                        ? pair.getValue().asStringLiteralExpr().asString()
                        : pair.getValue().toString());
    }

    public record AuditResult(
            String fileName,
            String methodName,
            String agentName,
            boolean aiGenerated,
            boolean humanModified) {

        public String getFileName() {
            return fileName;
        }

        public String getMethodName() {
            return methodName;
        }

        public String getAgentName() {
            return agentName;
        }

        public boolean isAiGenerated() {
            return aiGenerated;
        }

        public boolean isHumanModified() {
            return humanModified;
        }
    }

    public record FileAudit(Path file, int totalMethods, int aiAnnotatedMethods, int humanModifiedMethods) {
    }

    public record AuditReport(
            Path sourceDirectory,
            int totalMethods,
            int aiAnnotatedMethods,
            int humanModifiedMethods,
            List<FileAudit> fileAudits) {

        public double aiPercentage() {
            if (totalMethods == 0) {
                return 0.0d;
            }
            return (aiAnnotatedMethods * 100.0d) / totalMethods;
        }

        public String toMarkdown() {
            DecimalFormat percentageFormat = (DecimalFormat) DecimalFormat.getInstance(Locale.US);
            percentageFormat.applyPattern("0.00");

            StringBuilder markdown = new StringBuilder();
            markdown.append("# AI Audit Report").append(System.lineSeparator()).append(System.lineSeparator());
            markdown.append("Source Directory: `").append(sourceDirectory.toAbsolutePath()).append('`')
                    .append(System.lineSeparator()).append(System.lineSeparator());
            markdown.append("## Summary").append(System.lineSeparator()).append(System.lineSeparator());
            markdown.append("- Total Methods: ").append(totalMethods).append(System.lineSeparator());
            markdown.append("- Methods with @AIOrigin: ").append(aiAnnotatedMethods).append(System.lineSeparator());
            markdown.append("- Methods with @HumanModified: ").append(humanModifiedMethods).append(System.lineSeparator());
            markdown.append("- AI Percentage: ").append(percentageFormat.format(aiPercentage())).append("%")
                    .append(System.lineSeparator()).append(System.lineSeparator());
            markdown.append("## File Breakdown").append(System.lineSeparator()).append(System.lineSeparator());
            markdown.append("| File | Total Methods | @AIOrigin | @HumanModified |").append(System.lineSeparator());
            markdown.append("| --- | ---: | ---: | ---: |").append(System.lineSeparator());

            for (FileAudit fileAudit : fileAudits) {
                markdown.append("| `").append(fileAudit.file()).append("` | ")
                        .append(fileAudit.totalMethods()).append(" | ")
                        .append(fileAudit.aiAnnotatedMethods()).append(" | ")
                        .append(fileAudit.humanModifiedMethods()).append(" |")
                        .append(System.lineSeparator());
            }

            return markdown.toString();
        }
    }
}
