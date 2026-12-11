package com.example.waitlist;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Thin command-line adapter over {@link CourseOfferingService}: parses a command, calls the service,
 * prints the result. It contains no business logic.
 *
 * <p>Start: {@code Cli --course C-201 --capacity 2 --prereq C-101}, then give commands on standard
 * input, one per line (see {@link #USAGE}). Works interactively and with piped or redirected input.
 *
 * <p>Exit codes: 0 normal, 1 I/O failure, 2 invalid startup arguments.
 */
public final class Cli {

    static final String USAGE = """
            Usage: Cli --course <id> --capacity <n> [--prereq <id[,id...]>]...

            Commands (one per line on standard input; blank lines and lines starting with # are ignored):
              learner <id> [completed-course ...]   register a learner (replaces an existing record)
              complete <id> <course>                record that a registered learner completed a course
              enroll <id>                           request a seat
              drop <id>                             give up a seat or leave the waitlist
              status <id>                           show where a learner stands (read-only)
              process                               run the promotion pass (after eligibility changed)
              show                                  print enrolled learners and the waitlist
              help                                  print this help
              quit                                  stop
            """;

    private Cli() {
    }

    public static void main(String[] args) {
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        int code = run(args, in, System.out, System.err);
        if (code != 0) {
            System.exit(code);
        }
    }

    static int run(String[] args, BufferedReader in, PrintStream out, PrintStream err) {
        Offering offering;
        try {
            offering = parseOffering(args);
        } catch (IllegalArgumentException e) {
            err.println("error: " + e.getMessage());
            err.print(USAGE);
            return 2;
        }
        InMemoryLearnerDirectory directory = new InMemoryLearnerDirectory();
        CourseOfferingService service = new CourseOfferingService(offering, directory);
        out.println("course " + offering.courseId() + ": capacity " + offering.capacity()
                + ", prerequisites " + offering.prerequisites());
        try {
            String line;
            boolean firstLine = true;
            while ((line = in.readLine()) != null) {
                if (firstLine) {
                    line = withoutByteOrderMark(line);
                    firstLine = false;
                }
                String trimmed = line.strip();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    continue;
                }
                if (!execute(trimmed.split("\\s+"), service, directory, out)) {
                    break;
                }
            }
        } catch (IOException e) {
            err.println("error: could not read input: " + e.getMessage());
            return 1;
        }
        return 0;
    }

    /**
     * Windows PowerShell prepends a byte-order mark (U+FEFF) when piping text to a program. It is not
     * whitespace, so without this the first command of a piped script would be misread and lost.
     */
    private static String withoutByteOrderMark(String line) {
        return !line.isEmpty() && line.charAt(0) == '﻿' ? line.substring(1) : line;
    }

    /** @return false when the session should end */
    private static boolean execute(String[] tokens, CourseOfferingService service,
                                   InMemoryLearnerDirectory directory, PrintStream out) {
        String command = tokens[0].toLowerCase(Locale.ROOT);
        try {
            switch (command) {
                case "learner" -> {
                    requireArgs(tokens, 2, Integer.MAX_VALUE, "learner <id> [completed-course ...]");
                    directory.register(tokens[1], Arrays.copyOfRange(tokens, 2, tokens.length));
                    out.println("registered " + tokens[1] + " (completed: "
                            + List.of(Arrays.copyOfRange(tokens, 2, tokens.length)) + ")");
                }
                case "complete" -> {
                    requireArgs(tokens, 3, 3, "complete <id> <course>");
                    directory.markCompleted(tokens[1], tokens[2]);
                    out.println(tokens[1] + " completed " + tokens[2]);
                }
                case "enroll" -> {
                    requireArgs(tokens, 2, 2, "enroll <id>");
                    print(out, "enroll", service.enroll(tokens[1]));
                }
                case "drop" -> {
                    requireArgs(tokens, 2, 2, "drop <id>");
                    print(out, "drop", service.drop(tokens[1]));
                }
                case "status" -> {
                    requireArgs(tokens, 2, 2, "status <id>");
                    print(out, "status", service.status(tokens[1]));
                }
                case "process" -> {
                    requireArgs(tokens, 1, 1, "process");
                    printReport(out, service.processWaitlist());
                }
                case "show" -> {
                    requireArgs(tokens, 1, 1, "show");
                    printSnapshot(out, service.snapshot());
                }
                case "help" -> out.print(USAGE);
                case "quit", "exit" -> {
                    return false;
                }
                default -> out.println("error: unknown command '" + tokens[0] + "' (type help)");
            }
        } catch (IllegalArgumentException e) {
            out.println("error: " + e.getMessage());
        }
        return true;
    }

    private static void requireArgs(String[] tokens, int min, int max, String usage) {
        if (tokens.length < min || tokens.length > max) {
            throw new IllegalArgumentException("usage: " + usage);
        }
    }

    private static void print(PrintStream out, String operation, RegistrationResult r) {
        String id = r.learnerId().isEmpty() ? "" : " " + r.learnerId();
        String position = r.waitlistPosition() > 0 ? " (position " + r.waitlistPosition() + ")" : "";
        out.println(operation + id + " -> " + r.status() + position);
        out.println("  " + r.message());
        if (!r.missingPrerequisites().isEmpty()) {
            out.println("  missing prerequisites: " + r.missingPrerequisites());
        }
        printPromotions(out, r.promoted(), r.skipped());
    }

    private static void printReport(PrintStream out, PromotionReport report) {
        out.println("process -> promoted " + report.promoted());
        printPromotions(out, List.of(), report.skipped());
    }

    private static void printPromotions(PrintStream out, List<String> promoted, List<SkippedLearner> skipped) {
        if (!promoted.isEmpty()) {
            out.println("  promoted: " + promoted);
        }
        for (SkippedLearner s : skipped) {
            out.println("  skipped: " + s.learnerId() + " (missing " + s.missingPrerequisites() + ") - "
                    + s.message());
        }
    }

    private static void printSnapshot(PrintStream out, OfferingSnapshot s) {
        out.println("enrolled (" + s.enrolled().size() + "/" + s.capacity() + "): " + s.enrolled());
        out.println("waitlist (" + s.waitlist().size() + "): " + s.waitlist());
    }

    /** @throws IllegalArgumentException for unknown options, missing required options or bad values */
    static Offering parseOffering(String[] args) {
        String course = null;
        Integer capacity = null;
        Set<String> prerequisites = new LinkedHashSet<>();
        for (int i = 0; i < args.length; i++) {
            String option = args[i];
            switch (option) {
                case "--course" -> course = valueOf(args, ++i, option);
                case "--capacity" -> {
                    String raw = valueOf(args, ++i, option);
                    try {
                        capacity = Integer.valueOf(raw.strip());
                    } catch (NumberFormatException e) {
                        throw new IllegalArgumentException("--capacity must be a whole number but was '" + raw + "'");
                    }
                }
                case "--prereq" -> prerequisites.addAll(Arrays.asList(valueOf(args, ++i, option).split(",")));
                default -> throw new IllegalArgumentException("unknown option '" + option + "'");
            }
        }
        if (course == null) {
            throw new IllegalArgumentException("--course is required");
        }
        if (capacity == null) {
            throw new IllegalArgumentException("--capacity is required");
        }
        return new Offering(course, capacity, prerequisites);
    }

    private static String valueOf(String[] args, int index, String option) {
        if (index >= args.length) {
            throw new IllegalArgumentException(option + " needs a value");
        }
        return args[index];
    }
}
