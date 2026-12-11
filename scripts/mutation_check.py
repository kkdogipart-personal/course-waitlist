"""Mutation check: break the code on purpose and confirm the test suite notices.

For each mutation this script edits a source file, runs `mvn test`, and records whether the suite
FAILED (good: the bug was caught) or still PASSED (bad: a gap in the tests). The original files are
always restored afterwards, even if the script is interrupted.

Run from the project root:   python -I scripts/mutation_check.py
Writes:                      target/mutation-report.md
"""

import re
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src" / "main" / "java" / "com" / "example" / "waitlist"
SERVICE = SRC / "CourseOfferingService.java"
OFFERING = SRC / "Offering.java"
IDS = SRC / "Ids.java"

# (id, description, file, [(old, new, expected_occurrences)])
MUTATIONS = [
    ("M01", "Promote LIFO instead of FIFO (iterate the queue from the back)", SERVICE, [
        ("Iterator<String> queue = waitlist.iterator();",
         "Iterator<String> queue = new java.util.ArrayDeque<>(waitlist).descendingIterator();", 1),
        ("                queue.remove();\n                enrolled.add(waiter);",
         "                waitlist.remove(waiter);\n                enrolled.add(waiter);", 1),
    ]),
    ("M02", "Remove the capacity check (a seat is always free)", SERVICE, [
        ("return enrolled.size() < offering.capacity();", "return true;", 1),
    ]),
    ("M03", "Promote without checking eligibility", SERVICE, [
        ("Eligibility eligibility = eligibilityOf(waiter);\n            if (eligibility.eligible()) {",
         "Eligibility eligibility = eligibilityOf(waiter);\n            if (true) {", 1),
    ]),
    ("M04", "A repeated/unregistered drop evicts someone (frees a seat it should not)", SERVICE, [
        ("if (enrolled.remove(id)) {",
         "if (enrolled.remove(id) || (!waitlist.contains(id) && !enrolled.isEmpty()"
         " && enrolled.remove(enrolled.iterator().next()))) {", 1),
    ]),
    ("M05", "Do not run the promotion pass before a new learner enrolls", SERVICE, [
        ("// Run the pass first so a waiter who has become eligible cannot be overtaken (invariant I5).\n"
         "        PromotionReport report = fillSeats();",
         "PromotionReport report = PromotionReport.none();", 1),
    ]),
    ("M06", "Do not run the promotion pass for a repeat request from a waitlisted learner", SERVICE, [
        ("private RegistrationResult repeatRequestFromWaitlistedLearner(String id) {\n        PromotionReport report = fillSeats();",
         "private RegistrationResult repeatRequestFromWaitlistedLearner(String id) {\n        PromotionReport report = PromotionReport.none();", 1),
    ]),
    ("M07", "Enroll an ineligible learner directly when a seat is free", SERVICE, [
        ("if (hasFreeSeat() && eligibility.eligible()) {", "if (hasFreeSeat()) {", 1),
    ]),
    ("M08", "Skip-and-REMOVE: delete an ineligible waiter when passed over", SERVICE, [
        ("            } else {\n                skipped.add(",
         "            } else {\n                queue.remove();\n                skipped.add(", 1),
    ]),
    ("M09", "Block at the head: stop the pass at the first ineligible waiter", SERVICE, [
        ("            } else {\n                skipped.add(new SkippedLearner(waiter, eligibility.missing(), skippedMessage(eligibility)));",
         "            } else {\n                skipped.add(new SkippedLearner(waiter, eligibility.missing(), skippedMessage(eligibility)));\n                break;", 1),
    ]),
    ("M10", "Remove the lock (each call locks a fresh object, so nothing is mutually exclusive)", SERVICE, [
        ("synchronized (lock) {", "synchronized (new Object()) {", 5),
    ]),
    ("M11", "Waitlist positions start at 0", SERVICE, [
        ("int position = 1;", "int position = 0;", 1),
    ]),
    ("M12", "Leaving the waitlist does not remove the learner", SERVICE, [
        ("if (waitlist.remove(id)) {", "if (waitlist.contains(id)) {", 1),
    ]),
    ("M13", "Learner IDs are not trimmed", IDS, [
        ("String trimmed = raw.strip();", "String trimmed = raw;", 1),
    ]),
    ("M14", "Do not reject unknown learners on enroll", SERVICE, [
        ("if (directory.completedCourses(id).isEmpty()) {\n                return RegistrationResult.simple(Status.UNKNOWN_LEARNER",
         "if (false) {\n                return RegistrationResult.simple(Status.UNKNOWN_LEARNER", 1),
    ]),
    ("M15", "Prerequisites use OR instead of AND (any one completed prerequisite is enough)", OFFERING, [
        ("return prerequisites.stream().filter(p -> !completedCourses.contains(p)).toList();",
         "return prerequisites.stream().anyMatch(completedCourses::contains) ? List.of()"
         " : prerequisites.stream().toList();", 1),
    ]),
    ("M16", "Dropping an enrolled learner does not run the promotion pass", SERVICE, [
        ("if (enrolled.remove(id)) {\n                PromotionReport report = fillSeats();",
         "if (enrolled.remove(id)) {\n                PromotionReport report = PromotionReport.none();", 1),
    ]),
    ("M17", "processWaitlist does nothing", SERVICE, [
        ("        synchronized (lock) {\n            return fillSeats();",
         "        synchronized (lock) {\n            return PromotionReport.none();", 1),
    ]),
    ("M18", "Duplicate enroll of an enrolled learner is not detected", SERVICE, [
        ("if (enrolled.contains(id)) {\n                return RegistrationResult.simple(Status.ALREADY_ENROLLED",
         "if (false) {\n                return RegistrationResult.simple(Status.ALREADY_ENROLLED", 1),
    ]),
    ("M19", "Duplicate enroll of a waitlisted learner is not detected", SERVICE, [
        ("if (waitlist.contains(id)) {\n                return repeatRequestFromWaitlistedLearner(id);",
         "if (false) {\n                return repeatRequestFromWaitlistedLearner(id);", 1),
    ]),
    ("M20", "Eligibility is never re-read at promotion: waiters are always treated as eligible", SERVICE, [
        ("private Eligibility eligibilityOf(String id) {\n        Optional<Set<String>> completed",
         "private Eligibility eligibilityOf(String id) {\n        if (waitlist.contains(id)) {\n            return new Eligibility(true, List.of(), false);\n        }\n        Optional<Set<String>> completed", 1),
    ]),
    # Added after the independent code review: each one reverses a fix the review led to.
    ("M21", "A failing directory is not absorbed (exception escapes the promotion pass)", SERVICE, [
        ("        try {\n            completed = directory.completedCourses(id);\n        } catch (RuntimeException directoryFailure) {\n            completed = Optional.empty();\n        }",
         "        completed = directory.completedCourses(id);", 1),
    ]),
    ("M22", "A new learner's eligibility is read before the promotion pass (stale)", SERVICE, [
        ("        PromotionReport report = fillSeats();\n        // Read the newcomer's eligibility only now, after the pass, so it is as current as the waiters'.\n        Eligibility eligibility = eligibilityOf(id);",
         "        Eligibility eligibility = eligibilityOf(id);\n        PromotionReport report = fillSeats();", 1),
    ]),
    ("M23", "An already-enrolled learner whose record vanished is reported UNKNOWN (check order reversed)", SERVICE, [
        ("            if (enrolled.contains(id)) {\n                return RegistrationResult.simple(Status.ALREADY_ENROLLED, id,",
         "            if (directory.completedCourses(id).isEmpty()) {\n                return RegistrationResult.simple(Status.UNKNOWN_LEARNER, id, \"x\");\n            }\n            if (enrolled.contains(id)) {\n                return RegistrationResult.simple(Status.ALREADY_ENROLLED, id,", 1),
    ]),
]


def run_tests():
    mvn = shutil.which("mvn")
    result = subprocess.run([mvn, "-B", "-q", "test"], cwd=ROOT, capture_output=True, text=True,
                            encoding="utf-8", errors="replace")
    return result.returncode, result.stdout + result.stderr


def failing_tests(output):
    # Matches both "[ERROR]   FooTest.method:42" and "[ERROR] com.example.FooTest.method -- Time elapsed".
    names = re.findall(r"^\[ERROR\]\s+(?:[\w.]*\.)?(\w+Test\.\w+)", output, flags=re.MULTILINE)
    seen = []
    for name in names:
        if name not in seen:
            seen.append(name)
    return seen


def read(path):
    # Bytes in, bytes out: never let the platform rewrite line endings of the real sources.
    return path.read_bytes().decode("utf-8")


def write(path, text):
    path.write_bytes(text.encode("utf-8"))


def main():
    originals = {path: read(path) for path in {SERVICE, OFFERING, IDS}}
    rows = []
    try:
        print("Baseline run (unmodified code)...", flush=True)
        code, output = run_tests()
        if code != 0:
            print("Baseline tests do not pass; fix that first.\n" + output[-2000:])
            return 1
        for mutation_id, description, path, replacements in MUTATIONS:
            text = originals[path]
            ok = True
            for old, new, expected in replacements:
                found = text.count(old)
                if found != expected:
                    rows.append((mutation_id, description, "BAD MUTATION", f"pattern found {found}x, expected {expected}x"))
                    ok = False
                    break
                text = text.replace(old, new)
            if not ok:
                print(f"{mutation_id}: BAD MUTATION", flush=True)
                continue
            write(path, text)
            try:
                code, output = run_tests()
            finally:
                write(path, originals[path])
            if "COMPILATION ERROR" in output or "COMPILATION FAILURE" in output:
                verdict, detail = "INVALID (does not compile)", ""
            elif code == 0:
                verdict, detail = "SURVIVED  <-- test gap", ""
            else:
                caught = failing_tests(output)
                if caught:
                    verdict, detail = "CAUGHT", f"{len(caught)} failing; e.g. " + ", ".join(caught[:3])
                else:
                    # Maven failed but no failing test was named: could be a build/network problem, so do
                    # not count it as caught.
                    verdict, detail = "UNKNOWN (maven failed, no failing test found)", output[-300:].replace("\n", " ")
            rows.append((mutation_id, description, verdict, detail))
            print(f"{mutation_id}: {verdict}  {detail}", flush=True)
    finally:
        for path, text in originals.items():
            write(path, text)

    lines = ["| ID | Deliberate bug | Result | Failing tests (sample) |", "|----|----------------|--------|------------------------|"]
    for mutation_id, description, verdict, detail in rows:
        lines.append(f"| {mutation_id} | {description} | {verdict} | {detail} |")
    report = "\n".join(lines) + "\n"
    (ROOT / "target").mkdir(exist_ok=True)
    (ROOT / "target" / "mutation-report.md").write_text(report, encoding="utf-8")
    print("\n" + report)
    survivors = [r for r in rows if not r[2].startswith("CAUGHT")]
    print(f"{len(rows) - len(survivors)} of {len(rows)} mutations caught.")
    return 1 if survivors else 0


if __name__ == "__main__":
    sys.exit(main())
