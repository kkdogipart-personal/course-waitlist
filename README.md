# Course Waitlist

Enrollment, dropping and **FIFO waitlist promotion for one course offering** — a small, in-memory Java service with a thin command-line adapter. Built for the *Focused AI-Assisted Engineering Assessment: Course Waitlist*.

No starter project was supplied, so this uses the brief's fallback: a small service plus CLI over an in-memory store.

## Documents

| Document | What it is |
|----------|-----------|
| [`docs/DESIGN.md`](docs/DESIGN.md) | Design specification: assumptions, the waitlist policy, service boundary, data/API, invariants, concurrency, trade-offs, test traceability |
| [`docs/AI_USAGE_RECORD.md`](docs/AI_USAGE_RECORD.md) | Prompts used, AI responses, what was accepted / edited / rejected, and how each change was verified |
| [`docs/LIMITATIONS.md`](docs/LIMITATIONS.md) | Limitations and follow-up risks found within scope |
| [`docs/SELF_TEST.md`](docs/SELF_TEST.md) | **Start here to verify the work yourself:** step-by-step test run, one-command behaviour check, eight interactive scenarios with exact expected output, and a results sheet |

## The policy in one paragraph

A learner may wait on the waitlist **even if they are not eligible** (they have not completed every prerequisite) — but they are **never enrolled or promoted while ineligible**. When a seat is available the **earliest *eligible* waiter** is promoted. Ineligible waiters ahead of them are **skipped over and keep their place**, and are promoted later once they are eligible and a seat is free. An ineligible learner at the front of the queue is told they are next *only if they complete the missing prerequisites*. Eligibility is re-checked from current data every time a promotion is decided. Full detail and the reasoning: `docs/DESIGN.md` §2–§4.

## Requirements

- JDK 21
- Maven 3.6.3 or newer
- Internet access the first time (Maven downloads JUnit)

## Run the tests

```
mvn test
```

This runs all 276 tests, including the repeated multi-threaded concurrency tests (about 10 seconds). Expected ending: `Tests run: 276, Failures: 0, Errors: 0, Skipped: 0` and `BUILD SUCCESS`.

## Run the command-line prototype

Build, then start a session for one offering. Commands are read from standard input, one per line.

```
mvn -q -DskipTests compile
java -cp target/classes com.example.waitlist.Cli --course C-201 --capacity 2 --prereq C-101
```

Commands:

```
learner <id> [completed-course ...]   register a learner (replaces an existing record)
complete <id> <course>                record that a learner completed a course
enroll <id>                           request a seat
drop <id>                             give up a seat, or leave the waitlist
status <id>                           show where a learner stands (read-only)
process                               run the promotion pass (after eligibility changed)
show                                  print enrolled learners and the waitlist
help | quit
```

### Reproduce the worked example (design §4)

Bash / Git Bash:

```
java -cp target/classes com.example.waitlist.Cli --course C-201 --capacity 2 --prereq C-101 < examples/worked-example.txt
```

PowerShell (either form works; `<` redirection is not available in PowerShell itself, so pipe the file or go through `cmd`):

```
Get-Content examples\worked-example.txt | java -cp target\classes com.example.waitlist.Cli --course C-201 --capacity 2 --prereq C-101
cmd /c "java -cp target\classes com.example.waitlist.Cli --course C-201 --capacity 2 --prereq C-101 < examples\worked-example.txt"
```

`--prereq` may be repeated or comma-separated. Invalid startup arguments exit with code 2.

### Interactive use

Run the `java ...` line **without** any input file, then type commands and press Enter after each. Type `quit` (or press Ctrl+Z then Enter on Windows, Ctrl+D elsewhere) to stop. Nothing is saved between sessions.

## Check the behaviour yourself

`examples/behaviour-check.txt` walks through every acceptance criterion in one pass, with a comment above each step saying what it demonstrates. Run it and compare with the expected output:

```
cmd /c "java -cp target\classes com.example.waitlist.Cli --course C-201 --capacity 1 --prereq C-101 < examples\behaviour-check.txt" > actual.txt
fc actual.txt examples\behaviour-check.expected.txt
```

(Git Bash / Linux / macOS: `java -cp target/classes com.example.waitlist.Cli --course C-201 --capacity 1 --prereq C-101 < examples/behaviour-check.txt | diff - examples/behaviour-check.expected.txt`.) No differences means the behaviour matches. The automated `CliTest` does the same comparison for both example scripts.

What to look for (capacity 1, prerequisite C-101; A and B are eligible, D is not):

| You type | You should see | Criterion |
|----------|----------------|-----------|
| `enroll A` | `ENROLLED` | 1 |
| `enroll A` again | `ALREADY_ENROLLED`, nothing changes | 2 |
| `enroll B` (course full) | `WAITLISTED (position 1)` | 2 |
| `enroll B` again | `ALREADY_WAITLISTED (position 1)`; `show` lists B once | 2 |
| `enroll D` (ineligible) | `WAITLISTED (position 2)` and a message to complete C-101 | 4 |
| `drop A` | `DROPPED`, `promoted: [B]` — the earliest eligible waiter | 3 |
| `drop A` again | `NOT_REGISTERED`; nobody promoted; `show` unchanged | 5 |
| `drop nobody`, `enroll ghost` | `NOT_REGISTERED`, `UNKNOWN_LEARNER`; nothing changes | 5 |
| `drop B` | `DROPPED`; D is `skipped` (ineligible) and keeps their place; the seat stays open | 4 |
| `status D` | position 1 and "you can be enrolled only once you complete: C-101" | 4 |
| `complete D C-101`, then `process` | `promoted: [D]` | 3, 4 |

Concurrency (criterion 6) is checked by `ConcurrencyTest` in `mvn test`.

For a fuller, step-by-step version with eight interactive scenarios and the exact expected output for every command, see [`docs/SELF_TEST.md`](docs/SELF_TEST.md).

## Use it as a library

```java
InMemoryLearnerDirectory directory = new InMemoryLearnerDirectory();
directory.register("alice", "C-101");   // has completed C-101
directory.register("bob");              // has completed nothing

CourseOfferingService service =
        new CourseOfferingService(Offering.of("C-201", 1, "C-101"), directory);

service.enroll("alice");   // ENROLLED
service.enroll("bob");     // WAITLISTED, position 1 - ineligible, told what to complete
service.drop("alice");     // DROPPED; bob is skipped (still ineligible) and keeps position 1
directory.markCompleted("bob", "C-101");
service.processWaitlist(); // bob is promoted
```

Every request returns a `RegistrationResult` (status, message, waitlist position, missing prerequisites, who was promoted, who was skipped). Bad requests never throw and never change state.

## Project layout

```
src/main/java/com/example/waitlist/
  CourseOfferingService.java   the service: enroll, drop, processWaitlist, status, snapshot (one lock)
  Offering.java                course ID, capacity, prerequisites (immutable, validated)
  LearnerDirectory.java        read-only port for "what has this learner completed?"
  InMemoryLearnerDirectory.java  thread-safe in-memory implementation
  Status / RegistrationResult / SkippedLearner / PromotionReport / OfferingSnapshot   result types
  Cli.java                     thin command-line adapter (no business logic)
src/test/java/com/example/waitlist/
  EnrollmentTest, DropTest, WaitlistPolicyTest   acceptance criteria 1-5
  ConcurrencyTest                                acceptance criterion 6 (concurrency)
  DirectoryEdgeCasesTest                         a failing or changing learner directory
  OfferingTest, InMemoryLearnerDirectoryTest, ResultTypesTest, CliTest
  Invariants, Fixture                            test support: the invariant checker run after every operation
examples/worked-example.txt    the design's six-step example as a CLI script
examples/worked-example.expected.txt   its verified output (the CLI test compares against this)
examples/behaviour-check.txt   a one-pass walkthrough of the acceptance criteria, with comments
examples/behaviour-check.expected.txt  its verified output (also compared by a CLI test)
scripts/mutation_check.py      independent verification: break the code on purpose, confirm tests fail
docs/                          design, AI usage record, limitations
```

## Verification beyond "the tests pass"

`python -I scripts/mutation_check.py` (about 6 minutes) deliberately breaks the code in 23 ways (LIFO promotion, no capacity check, ineligible learners promoted, skip-and-remove instead of retain, removed lock, …) and confirms the test suite fails for each. It restores the original code afterwards. The results table is in `docs/AI_USAGE_RECORD.md` (Entry 8).

The compiler runs with `-Xlint:all -Werror`, so any compiler warning fails the build.
