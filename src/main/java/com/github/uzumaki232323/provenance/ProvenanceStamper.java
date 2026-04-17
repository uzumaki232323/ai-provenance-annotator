package com.github.uzumaki232323.provenance;

import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.ImportDeclaration;
import com.github.javaparser.ast.NodeList;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.expr.DoubleLiteralExpr;
import com.github.javaparser.ast.expr.MemberValuePair;
import com.github.javaparser.ast.expr.NormalAnnotationExpr;
import com.github.javaparser.ast.expr.StringLiteralExpr;
import com.github.javaparser.ast.nodeTypes.NodeWithAnnotations;
import com.github.uzumaki232323.provenance.annotations.AIOrigin;
import com.github.uzumaki232323.provenance.annotations.HumanModified;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public class ProvenanceStamper {

    public CompilationUnit readJavaFile(Path javaFile) throws IOException {
        StaticJavaParser.getParserConfiguration()
                .setLanguageLevel(ParserConfiguration.LanguageLevel.BLEEDING_EDGE);
        return StaticJavaParser.parse(javaFile);
    }

    public List<MethodDeclaration> findMethods(Path javaFile) throws IOException {
        return readJavaFile(javaFile).findAll(MethodDeclaration.class);
    }

    public boolean stampFirstMethod(Path javaFile, String modelName) throws IOException {
        return stampFirstMethod(javaFile, modelName, LocalDate.now().toString(), 1.0d);
    }

    public boolean stampFirstMethod(
            Path javaFile,
            String modelName,
            String generationDate,
            double confidenceScore) throws IOException {
        CompilationUnit compilationUnit = readJavaFile(javaFile);
        Optional<MethodDeclaration> firstMethod = compilationUnit.findFirst(MethodDeclaration.class);
        if (firstMethod.isEmpty()) {
            return false;
        }

        ensureAIOriginImport(compilationUnit);
        addAIOriginAnnotation(firstMethod.get(), modelName, generationDate, confidenceScore);
        save(javaFile, compilationUnit);
        return true;
    }

    public boolean markFirstAiMethodAsHumanModified(
            Path javaFile,
            String editorName,
            String editDate,
            String changeSummary) throws IOException {
        CompilationUnit compilationUnit = readJavaFile(javaFile);
        Optional<MethodDeclaration> stampedMethod = compilationUnit.findAll(MethodDeclaration.class).stream()
                .filter(method -> method.getAnnotations().stream()
                        .anyMatch(annotation -> annotation.getNameAsString().equals(AIOrigin.class.getSimpleName())
                                || annotation.getNameAsString().equals(AIOrigin.class.getName())))
                .findFirst();
        if (stampedMethod.isEmpty()) {
            return false;
        }

        ensureHumanModifiedImport(compilationUnit);
        addHumanModifiedAnnotation(stampedMethod.get(), editorName, editDate, changeSummary);
        save(javaFile, compilationUnit);
        return true;
    }

    public void addAIOriginAnnotation(
            MethodDeclaration method,
            String modelName,
            String generationDate,
            double confidenceScore) {
        removeExistingAnnotation(method, AIOrigin.class.getSimpleName(), AIOrigin.class.getName());
        method.addAnnotation(createAIOriginAnnotation(modelName, generationDate, confidenceScore));
    }

    public void save(Path javaFile, CompilationUnit compilationUnit) throws IOException {
        Files.writeString(javaFile, compilationUnit.toString());
    }

    public void addHumanModifiedAnnotation(
            MethodDeclaration method,
            String editorName,
            String editDate,
            String changeSummary) {
        removeExistingAnnotation(method, HumanModified.class.getSimpleName(), HumanModified.class.getName());
        method.addAnnotation(createHumanModifiedAnnotation(editorName, editDate, changeSummary));
    }

    private NormalAnnotationExpr createAIOriginAnnotation(
            String modelName,
            String generationDate,
            double confidenceScore) {
        NodeList<MemberValuePair> pairs = new NodeList<>();
        pairs.add(new MemberValuePair("modelName", new StringLiteralExpr(modelName)));
        pairs.add(new MemberValuePair("generationDate", new StringLiteralExpr(generationDate)));
        pairs.add(new MemberValuePair("confidenceScore", new DoubleLiteralExpr(String.valueOf(confidenceScore))));
        return new NormalAnnotationExpr(StaticJavaParser.parseName(AIOrigin.class.getSimpleName()), pairs);
    }

    private NormalAnnotationExpr createHumanModifiedAnnotation(
            String editorName,
            String editDate,
            String changeSummary) {
        NodeList<MemberValuePair> pairs = new NodeList<>();
        pairs.add(new MemberValuePair("editorName", new StringLiteralExpr(editorName)));
        pairs.add(new MemberValuePair("editDate", new StringLiteralExpr(editDate)));
        pairs.add(new MemberValuePair("changeSummary", new StringLiteralExpr(changeSummary)));
        return new NormalAnnotationExpr(StaticJavaParser.parseName(HumanModified.class.getSimpleName()), pairs);
    }

    private void ensureAIOriginImport(CompilationUnit compilationUnit) {
        boolean alreadyImported = compilationUnit.getImports().stream()
                .map(ImportDeclaration::getNameAsString)
                .anyMatch(AIOrigin.class.getName()::equals);
        if (!alreadyImported) {
            compilationUnit.addImport(AIOrigin.class);
        }
    }

    private void ensureHumanModifiedImport(CompilationUnit compilationUnit) {
        boolean alreadyImported = compilationUnit.getImports().stream()
                .map(ImportDeclaration::getNameAsString)
                .anyMatch(HumanModified.class.getName()::equals);
        if (!alreadyImported) {
            compilationUnit.addImport(HumanModified.class);
        }
    }

    private void removeExistingAnnotation(NodeWithAnnotations<?> node, String simpleName, String qualifiedName) {
        node.getAnnotations().removeIf(annotation ->
                annotation.getNameAsString().equals(simpleName)
                        || annotation.getNameAsString().equals(qualifiedName));
    }
}
