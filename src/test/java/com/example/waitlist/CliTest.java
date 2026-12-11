package com.example.waitlist;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The CLI is a thin adapter; these tests check parsing, error handling and the worked example. */
class CliTest {

    private static final String[] ARGS = {"--course", "C-201", "--capacity", "2", "--prereq", "C-101"};

    private record Run(int exitCode, String out, String err) {
        List<String> outLines() {
            return out.lines().toList();
        }
    }

    private static Run run(String script, String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int code = Cli.run(args, new BufferedReader(new StringReader(script)),
                new PrintStream(out, true, StandardCharsets.UTF_8), new PrintStream(err, true, StandardCharsets.UTF_8));
        return new Run(code, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    }

    // ------------------------------------------------------------------ worked example end to end

    /** Maven runs tests with the project directory as {@code basedir}; fall back to the working directory. */
    private static Path example(String fileName) {
        return Path.of(System.getProperty("basedir", "."), "examples", fileName);
    }

    @Test
    void workedExampleFromTheDesignProducesExactlyTheDocumentedTranscript() throws IOException {
        String script = Files.readString(example("worked-example.txt"), StandardCharsets.UTF_8);
        // The golden transcript was checked by hand against the six steps in docs/DESIGN.md section 4.
        List<String> expected = Files.readAllLines(example("worked-example.expected.txt"), StandardCharsets.UTF_8);

        Run run = run(script, ARGS);

        assertEquals(0, run.exitCode());
        assertEquals("", run.err());
        assertEquals(expected, run.outLines());
    }

    @Test
    void behaviourCheckScriptProducesExactlyItsGoldenTranscript() throws IOException {
        // examples/behaviour-check.txt walks through the acceptance criteria; the README tells readers to
        // run it and compare. The golden transcript was checked by hand against each comment in the script.
        String script = Files.readString(example("behaviour-check.txt"), StandardCharsets.UTF_8);
        List<String> expected = Files.readAllLines(example("behaviour-check.expected.txt"), StandardCharsets.UTF_8);

        Run run = run(script, "--course", "C-201", "--capacity", "1", "--prereq", "C-101");

        assertEquals(0, run.exitCode());
        assertEquals("", run.err());
        assertEquals(expected, run.outLines());
    }

    // ------------------------------------------------------------------ commands

    @Test
    void blankLinesAndCommentsAreIgnoredAndCommandsAreCaseInsensitive() {
        Run run = run("""

                # a comment
                LEARNER A C-101
                   ENROLL A
                """, ARGS);

        assertEquals(0, run.exitCode());
        assertTrue(run.out().contains("registered A (completed: [C-101])"));
        assertTrue(run.out().contains("enroll A -> ENROLLED"));
        assertFalse(run.out().contains("error"));
    }

    @Test
    void aLeadingByteOrderMarkOnTheInputIsIgnored() {
        // Windows PowerShell prepends a BOM (U+FEFF) when piping text to a program. Without handling it
        // the first command is misread (for example as "﻿learner"), which silently loses a command.
        Run run = run("﻿learner A C-101\nenroll A\n", ARGS);

        assertEquals(0, run.exitCode());
        assertFalse(run.out().contains("error"), run.out());
        assertTrue(run.out().contains("registered A (completed: [C-101])"));
        assertTrue(run.out().contains("enroll A -> ENROLLED"));
    }

    @Test
    void aBomBeforeACommentLineIsIgnoredToo() {
        Run run = run("﻿# a comment\nlearner A C-101\n", ARGS);

        assertFalse(run.out().contains("error"), run.out());
        assertTrue(run.out().contains("registered A"));
    }

    @Test
    void quitStopsProcessingFurtherCommands() {
        Run run = run("learner A C-101\nquit\nenroll A\n", ARGS);

        assertEquals(0, run.exitCode());
        assertFalse(run.out().contains("enroll A"));
    }

    @Test
    void unknownCommandIsReportedAndTheSessionContinues() {
        Run run = run("bogus\nlearner A C-101\nenroll A\n", ARGS);

        assertEquals(0, run.exitCode());
        assertTrue(run.out().contains("error: unknown command 'bogus' (type help)"));
        assertTrue(run.out().contains("enroll A -> ENROLLED"));
    }

    @Test
    void wrongArgumentCountsPrintUsageAndContinue() {
        Run run = run("enroll\nenroll A B\ndrop\nstatus\ncomplete A\nshow now\nlearner\n", ARGS);

        assertEquals(0, run.exitCode());
        assertTrue(run.out().contains("error: usage: enroll <id>"));
        assertTrue(run.out().contains("error: usage: drop <id>"));
        assertTrue(run.out().contains("error: usage: status <id>"));
        assertTrue(run.out().contains("error: usage: complete <id> <course>"));
        assertTrue(run.out().contains("error: usage: show"));
        assertTrue(run.out().contains("error: usage: learner <id> [completed-course ...]"));
    }

    @Test
    void completingForAnUnknownLearnerIsAnErrorNotACrash() {
        Run run = run("complete ghost C-101\nenroll ghost\n", ARGS);

        assertEquals(0, run.exitCode());
        assertTrue(run.out().contains("error: unknown learner: ghost"));
        assertTrue(run.out().contains("enroll ghost -> UNKNOWN_LEARNER"));
    }

    @Test
    void duplicateAndRepeatedRequestsShowClearResults() {
        Run run = run("""
                learner A C-101
                enroll A
                enroll A
                drop A
                drop A
                """, ARGS);

        assertTrue(run.out().contains("enroll A -> ALREADY_ENROLLED"));
        assertTrue(run.out().contains("drop A -> DROPPED"));
        assertTrue(run.out().contains("drop A -> NOT_REGISTERED"));
    }

    @Test
    void processCommandPromotesAnEligibleWaiter() {
        Run run = run("""
                learner A C-101
                learner D
                enroll A
                enroll D
                drop A
                complete D C-101
                process
                show
                """, "--course", "C-201", "--capacity", "1", "--prereq", "C-101");

        assertTrue(run.out().contains("process -> promoted [D]"));
        assertTrue(run.outLines().contains("enrolled (1/1): [D]"));
    }

    @Test
    void helpPrintsUsage() {
        assertTrue(run("help\n", ARGS).out().contains("Commands (one per line"));
    }

    @Test
    void aCommandWithoutAnIdIsAUsageErrorAndLaterCommandsStillRun() {
        // The CLI tokenises on whitespace, so a blank ID cannot reach the service from here; the
        // service's own handling of blank IDs is covered in EnrollmentTest and DropTest.
        Run run = run("learner A C-101\ndrop \nenroll A\n", ARGS);

        assertEquals(0, run.exitCode());
        assertTrue(run.out().contains("error: usage: drop <id>"));
        assertTrue(run.out().contains("enroll A -> ENROLLED"));
    }

    // ------------------------------------------------------------------ startup arguments

    @Test
    void missingCourseOrCapacityExitsWithTwo() {
        Run noCourse = run("", "--capacity", "2");
        assertEquals(2, noCourse.exitCode());
        assertTrue(noCourse.err().contains("--course is required"));

        Run noCapacity = run("", "--course", "C-201");
        assertEquals(2, noCapacity.exitCode());
        assertTrue(noCapacity.err().contains("--capacity is required"));
    }

    @Test
    void invalidStartupValuesExitWithTwoAndNeverStartTheSession() {
        for (String[] args : List.<String[]>of(
                new String[] {"--course", "C-201", "--capacity", "zero"},
                new String[] {"--course", "C-201", "--capacity", "0"},
                new String[] {"--course", "C-201", "--capacity", "-3"},
                new String[] {"--course", " ", "--capacity", "2"},
                new String[] {"--course", "C-201", "--capacity", "2", "--prereq", "C-201"},
                new String[] {"--course", "C-201", "--capacity", "2", "--prereq", ""},
                new String[] {"--course", "C-201", "--capacity", "2", "--prereq", "C-101,,C-102"},
                new String[] {"--course", "C-201", "--capacity", "2", "--bogus"},
                new String[] {"--course"},
                new String[] {"--capacity"})) {
            Run run = run("enroll A\n", args);
            assertEquals(2, run.exitCode(), String.join(" ", args));
            assertTrue(run.err().startsWith("error: "), String.join(" ", args));
            assertEquals("", run.out(), "no session output on bad arguments");
        }
    }

    @Test
    void prerequisitesMayBeRepeatedOrCommaSeparated() {
        Offering offering = Cli.parseOffering(new String[] {
                "--course", "C-201", "--capacity", "4", "--prereq", "C-101,C-102", "--prereq", "C-103"});

        assertEquals(Set.of("C-101", "C-102", "C-103"), offering.prerequisites());
        assertEquals(4, offering.capacity());
    }

    @Test
    void parseOfferingRejectsBadInput() {
        assertThrows(IllegalArgumentException.class, () -> Cli.parseOffering(new String[0]));
    }

    @Test
    void offeringWithoutPrerequisitesIsAllowed() {
        Run run = run("learner A\nenroll A\n", "--course", "C-201", "--capacity", "1");

        assertEquals(0, run.exitCode());
        assertTrue(run.out().contains("prerequisites []"));
        assertTrue(run.out().contains("enroll A -> ENROLLED"));
    }
}
