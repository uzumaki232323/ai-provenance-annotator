package com.github.uzumaki232323.provenance.cli;

import com.github.uzumaki232323.provenance.ProvenanceAuditor;
import com.github.uzumaki232323.provenance.ProvenanceStamper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

public final class ProvenanceCli {

    private ProvenanceCli() {
    }

    public static void main(String[] args) throws IOException {
        Map<String, String> options = parseArgs(args);
        if (options.containsKey("--stamp")) {
            runStamp(options);
            return;
        }

        if (options.containsKey("--mark-human")) {
            runMarkHuman(options);
            return;
        }

        if (options.containsKey("--audit")) {
            runAudit(options);
            return;
        }

        printUsage();
    }

    private static void runStamp(Map<String, String> options) throws IOException {
        String modelName = requireOption(options, "--model");
        Path target = Path.of(requireOption(options, "--target"));
        if (!Files.exists(target)) {
            throw new IllegalArgumentException("Target file does not exist: " + target);
        }

        ProvenanceStamper stamper = new ProvenanceStamper();
        boolean stamped = stamper.stampFirstMethod(target, modelName);
        if (!stamped) {
            throw new IllegalStateException("No methods were found in " + target);
        }

        System.out.println("Applied @AIOrigin to the first method in " + target.toAbsolutePath());
    }

    private static void runMarkHuman(Map<String, String> options) throws IOException {
        String editorName = requireOption(options, "--editor");
        String changeSummary = requireOption(options, "--summary");
        Path target = Path.of(requireOption(options, "--target"));
        if (!Files.exists(target)) {
            throw new IllegalArgumentException("Target file does not exist: " + target);
        }

        ProvenanceStamper stamper = new ProvenanceStamper();
        boolean marked = stamper.markFirstAiMethodAsHumanModified(
                target,
                editorName,
                LocalDate.now().toString(),
                changeSummary);
        if (!marked) {
            throw new IllegalStateException("No AI-stamped methods were found in " + target);
        }

        System.out.println("Applied @HumanModified to the first AI-stamped method in " + target.toAbsolutePath());
    }

    private static void runAudit(Map<String, String> options) throws IOException {
        Path sourceDirectory = Path.of(options.getOrDefault("--source", "."));
        ProvenanceAuditor auditor = new ProvenanceAuditor();
        Path report = auditor.generateMarkdownReport(sourceDirectory);
        System.out.println("Generated audit report at " + report.toAbsolutePath());
    }

    private static Map<String, String> parseArgs(String[] args) {
        Map<String, String> options = new HashMap<>();
        for (int index = 0; index < args.length; index++) {
            String argument = args[index];
            if ("--stamp".equals(argument) || "--mark-human".equals(argument) || "--audit".equals(argument)) {
                options.put(argument, "true");
                continue;
            }

            if (argument.startsWith("--")) {
                if (index + 1 >= args.length) {
                    throw new IllegalArgumentException("Missing value for option: " + argument);
                }
                options.put(argument, args[++index]);
            }
        }
        return options;
    }

    private static String requireOption(Map<String, String> options, String name) {
        String value = options.get(name);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing required option: " + name);
        }
        return value;
    }

    private static void printUsage() {
        System.out.println("""
                Usage:
                  java -jar provenance.jar --stamp --model "Gemini-3" --target ./src/Main.java
                  java -jar provenance.jar --mark-human --editor "Gaurav" --summary "Adjusted business logic" --target ./src/Main.java
                  java -jar provenance.jar --audit --source ./src
                """);
    }
}
