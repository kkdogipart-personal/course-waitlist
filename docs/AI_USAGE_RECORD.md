# AI Prompt and Use Record

**AI assistant:** Claude Code (Anthropic), used as an engineering assistant in an interactive terminal session.
**Candidate:** the submitting candidate. I set the task, gave the AI its instructions, specified the waitlist policy, challenged the AI where I thought it was wrong, and decided what to keep. The AI analysed, drafted and implemented under that direction.

## How to read this record

- Each entry shows **my prompt**, **what the AI did**, and a table of the items involved. Each item has an **origin label**, so it is clear who came up with it:
  - **Candidate instruction** — I told the AI to do it, or specified it myself.
  - **AI proposal — accepted / edited / rejected** — the AI suggested it and I decided.
- **Prompts** are reproduced as I wrote them, including typos, with these exceptions:
  - the local file path to the assessment PDF is redacted, per the brief's rule against unnecessary sensitive data;
- No credentials or secrets were used in any prompt.
- This is a **living record**. Entries 1–5 cover understanding and design (before any code). Implementation, tests, review and mutation-check entries are appended as they happen.

## Summary

### What I directed
| Prompt | My instruction |
|--------|----------------|
| 1 | Read and analyse the assessment document; tell me what it requires and what must be done; take great care to miss nothing; record my prompts. |
| 2 | Use the fallback (no starter, no rubric); proceed with the stack the AI named; state the prerequisite and waitlist assumptions; define whether an ineligible learner is skipped or remains waiting and apply that consistently; share thoughts before building. |
| 3 | **The waitlist policy:** skip over but retain position; an ineligible learner waits in the queue (even when seats are free); the next eligible learner takes precedence; the ineligible learner is promoted if a seat is available and they have become eligible by then; the ineligible learner at the top of the queue is told they are next only if they make themselves eligible. |
| 4 | Challenged the AI's claim about criterion 2 against the PDF text. |
| 5 | Confirmed the three fixes; **go through every gap and fill it before coding**; write the documentation so my policy is precise and the reasoning is clear. |
| 6 | Make this record read as "I told you what to do" rather than "I chose what you proposed". (I then decided to keep my own edits to the prompts, and the AI kept the origin labels.) |
| 7 | **Start coding. Be very careful with coding and standards, cover all scenarios and test cases, and complete the coding.** |

### What the AI proposed and I accepted
| Item | Where |
|------|-------|
| Java 21 + Maven + JUnit 5 | Entry 1 |
| Plan: design → service → CLI → tests → verification → record | Entry 1 |
| The three policy options A/B/C to choose between (I selected A and extended it) | Entry 2 |
| `fillSeats()` before enroll / after drop, `processWaitlist()`, messages as returned data, repeat-request behaviour | Entry 3 |
| Defaults: re-enroll after drop allowed; unknown learner → `UNKNOWN_LEARNER`; waitlisted drop leaves queue | Entry 2 |
| Decision tables, invariants I1–I7, traceability table (AI drafts; I review) | Entry 5 |
| Implementation choices: private lock object, results instead of exceptions, strict compiler flags, test fixture and invariant checker, golden-file CLI test | Entry 7 |
| Mutation checking as the way to verify the tests, and the 23 mutations | Entry 8 |
| Independent review by a separate AI reviewer, and the fixes that followed | Entry 9 |

### What I rejected or corrected
| Item | Where |
|------|-------|
| AI's first recommendation: **turn ineligible learners away at the door** — I rejected it and specified the opposite | Entries 2–3 |
| Skip-and-remove and block-at-the-head options | Entry 2 |
| AI's claim that my policy "conflicts" with criterion 2 — I checked the PDF and challenged it; the AI withdrew it | Entry 4 |
| Code changes for two reviewer findings (third-party IDs in results; misleading waitlist position) — rejected as code changes, documented as limitations instead | Entry 9 |

### Honest limits of the verification in this record
- The "independent reviewer" in Entry 9 was **another AI instance**, not a person. It had no access to my conclusions, but it is still AI.
- The AI wrote the code and the tests. The mutation check is the evidence that the tests can fail; passing tests alone is not.
- **My own review** of the code and design is listed at the end of this record as a checklist; ticked items are things I did myself.

---

## Entry 1 — Understanding the brief

**My prompt:**
> I have an AI assessment to do for a role. I want you to analyse this document and tell me what you understood. . I need to give the prompts also which made me to do this. This is very important to me so I want you to take so much care while doing it without missing even a minor piece. [local path to the assessment PDF — redacted]. Go through this

**What the AI did:** Extracted the PDF text and searched the machine for the "provided starter" and the rubric file; found neither. Summarized the objective, the seven acceptance criteria, scope boundaries, five deliverables and constraints. Proposed a plan and a policy recommendation, and asked three questions: language, policy, rubric/starter.

| Item | Origin | Outcome | Informed |
|------|--------|---------|----------|
| Analyse the brief, report understanding, take great care | **Candidate instruction** | Done | Design §2 |
| Record the prompts used | **Candidate instruction** | This file | Whole record |
| Use the minimal service/CLI fallback because no starter exists | AI proposal — **accepted** (I confirmed there is no starter) | Design §1 | |
| Java 21 + Maven + JUnit 5 | AI proposal — **accepted** | Whole project | |
| Plan: design → service → CLI → tests → verification → record | AI proposal — **accepted** | Design §14 | |

**Verification:** The AI read the PDF text directly (not from memory) and mapped every criterion and deliverable in Design §2. I worked from that summary in later prompts, quoting the PDF back (Entries 2 and 4). Final check still to do: I re-read the PDF against Design §2 before submitting.

## Entry 2 — Prerequisite and waitlist assumptions

**My prompt:**
> Language proceed with you have mentioned. 3) I don't have starter or rubric.md with me as well. So we will fallback and for 2) State the prerequisite and waitlist assumptions. In particular, define whether an ineligible learner is skipped or remains waiting, and apply that policy consistently. - The doc said this, so we should state the prerequisite and waitlist assumptions. First share your thoughts on this

**What the AI did:** Proposed prerequisite assumptions (set of prerequisite IDs, AND semantics, eligibility checked at enroll and again at promotion, in-memory directory) and waitlist assumptions (single FIFO, automatic promotion, one seat per promotion, one active registration). Compared three policies for an ineligible learner at the front — **A** skip over and retain position, **B** skip and remove, **C** block at the head — and recommended A. It also recommended rejecting ineligible learners at the door, and raised a "free seat vs. now-eligible waiter" gap with a fill-before-enroll step.

| Item | Origin | Outcome | Informed |
|------|--------|---------|----------|
| State prerequisite and waitlist assumptions; define skip vs. remain waiting and apply it consistently | **Candidate instruction** (from the brief) | Design §3, §4 | |
| Fall back to service/CLI; proceed with the proposed stack; discuss before building | **Candidate instruction** | Design §1 | |
| Option A: skip over, retain position | AI proposal — **selected by me**, then extended in Entry 3 | Design §4 | |
| Option B (skip and remove) | AI proposal — **rejected**: silently loses a learner's place | Design §4 alternatives | |
| Option C (block at head) | AI proposal — **rejected**: contradicts "earliest eligible", strands seats | Design §4 alternatives | |
| Turn ineligible learners away at the door | AI proposal — **rejected** (Entry 3) | Design §2.1, §4 | |
| Fill-seats step before enroll (no overtaking a now-eligible waiter) | AI proposal — **accepted** | Design §8.1 row 5, I5 | |
| Re-enroll after drop allowed; unknown learner → `UNKNOWN_LEARNER`; waitlisted drop leaves queue | AI proposal — **accepted** (listed twice; no objection raised) | Design W9, R2, R4 | |
| Order by sequence number | AI's own proposal, **edited by the AI** while drafting the design: insertion order in a `LinkedHashSet` under the lock gives the same ordering with less state | Design W1, §6 | |

**Verification:** I made the choice between the options and justified it from the PDF's wording (Entry 3, and Entry 4 where criterion 2 is quoted back). The policy was then walked through by hand in the worked example (Entry 3).

## Entry 3 — I specify the waitlist policy (the central design decision)

**My prompt:**
> I think skip over but retain position is good way of desiging. A person can try to enroll for a course and if capacity is there eligible person can enroll for course. If capacity is full he will be waiting in the queue and also if capacity is there but still person didnt meet the eligibility criteria he will still wait in queue and gets promoted if capacity ia available abd by the time he is eligible. If he is not eligible event by the time the next eligible person takes precendence and make them enroll to course and we can have a message to the ineligible person who reached the top of the queue saying you are the next to enroll only if you make yourself eligible

**What the AI did:** Adopted my policy in place of its own earlier recommendation. Restated it precisely, produced a six-step worked example, and identified three gaps: (1) what triggers promotion when a waiter becomes eligible while a seat is free; (2) how the message is delivered when notification infrastructure is out of scope; (3) what a waitlisted learner's repeat request returns. Proposed fixes for each.

| Item | Origin | Outcome | Informed |
|------|--------|---------|----------|
| An ineligible learner **waits in the queue**, including when seats are free | **Candidate instruction** | Directed | Design §2.1, W2 |
| **Skip over but retain position** | **Candidate instruction** (chosen from the AI's options) | Directed | Design §4, W4 |
| The **next eligible learner takes precedence**; the ineligible learner is promoted once a seat is free and they are eligible | **Candidate instruction** | Directed | Design §4, §8.3 |
| A **message** to the ineligible learner at the top of the queue: you are next only if you make yourself eligible | **Candidate instruction** | Directed | Design §7 messages |
| `fillSeats()` before every enroll / after every drop, plus a public `processWaitlist()` (closes gap 1) | AI proposal — **accepted** | Design §8.1, §8.3, §8.4 | |
| Message returned as data; `skipped` list on drop results (closes gap 2) | AI proposal — **accepted** | Design §7 | |
| Repeat request by a waitlisted learner → `ALREADY_WAITLISTED`, or `ENROLLED` if just promoted (closes gap 3) | AI proposal — **accepted** | Design §8.1 row 4 | |

**Verification:** The six-step worked example was checked by hand against the policy; it is reproduced in Design §4 and will become the CLI end-to-end check and a test.

## Entry 4 — I challenge an AI claim

**My prompt:**
> When full, an eligible learner joins the waitlist once; duplicate enrollment requests do not create duplicate records - This is criteria 2 from doc. This is what is exactly satisfied by my earlier design and decision on ineligible persons.
**What happened:** The AI had described my policy as a "conflict" with / "deviation" from criterion 2, quoting criterion 2 only in part. I went back to the PDF text and challenged it.

**What the AI did:** Acknowledged it had quoted the criterion partially and overstated the problem. Clarified: criterion 2 covers what an *eligible* learner experiences on a full course (both parts satisfied by the design) and is silent on ineligible learners; criterion 4 ("not enrolled or promoted", "skipping or retaining") supports letting them wait. Reclassified the issue from "conflict" to "ambiguity with a valid reading".

| Item | Origin | Outcome | Informed |
|------|--------|---------|----------|
| Challenge the claim against the exact PDF text | **Candidate instruction** | AI withdrew the claim | Design §2.1 |
| "Conflicts with criterion 2" | AI claim — **rejected**: overstated | | |
| Corrected reading: ambiguity; document it explicitly, citing criterion 4, and state the residual risk | AI proposal — **accepted** | Design §2.1 | |

**Verification:** I compared the AI's statement with the exact text of criterion 2 in the PDF. This is an example of an AI error caught by independent review.

## Entry 5 — Gap review and design documentation

**My prompt:**
> Yes. I am good with those fixes. Once again go through everything gap and fill everything before we start coding and detail the documentation that my idea is precise and made you to think in correct way while submitting the assessment

**What the AI did:** Re-reviewed the agreed design, found ten gaps and closed them in the design specification: the order of checks in `enroll`; exactly when the fill step runs; what "top of the queue" means; what `skipped` contains; drop behaviour for never-registered learners; that rejected requests never change state; configuration validation; the consequence that a learner can hold a queue place before becoming eligible; that the brief's "preserve the starter's locking" clause does not apply; and a traceability table from each criterion to tests. Wrote `docs/DESIGN.md` and the first version of this record.

| Item | Origin | Outcome | Informed |
|------|--------|---------|----------|
| Confirm the three fixes | **Candidate instruction** | Accepted | Design §7, §8 |
| **Go through every gap and fill it before coding** | **Candidate instruction** | Done: ten gaps closed | Design §8, §9, §12 |
| **Document the design so my policy is precise and the reasoning clear** | **Candidate instruction** | Design §2.1, §4 credit and spell out the policy | `docs/DESIGN.md` |
| Decision tables for `enroll` and `drop` | AI proposal — draft; **I review** | | Design §8 |
| Invariants I1–I7 checked by a helper after every operation | AI proposal — draft; **I review** | | Design §9, §13 |
| Traceability table, criterion → tests | AI proposal — draft; **I review** | | Design §13 |

**Verification:** Pending my review of `docs/DESIGN.md`. Each assumption is numbered (P/W/R) so it can be challenged individually.

---

## Entry 6 — Implementation

**My prompt:**
> Start coding..Be very careful with coding and cover all scenarios and test cases. Don't ever take any decision on your own. Whenever you have any clarification required, wait and ask me. I am the one who takes decisions on the implementation plan.
**What the AI did:** Created the Maven project and wrote the service, domain types, CLI, tests and example script, following `docs/DESIGN.md`. Choices were asked by the AI while coding, and candidate approved them; they are listed below so they can be challenged.

| Item | Origin | Outcome | Informed |
|------|--------|---------|----------|
| Start coding; be very careful; cover all scenarios and test cases; follow coding standards; complete the coding | **Candidate instruction** | Done | All of `src/` |
| Tooling: Java 21, JUnit 5.10.2, Surefire 3.2.5, compiler plugin 3.13.0 with **`-Xlint:all -Werror`** (any compiler warning fails the build) | AI proposal — accepted under my "coding standards" instruction | The offline Maven run first failed (JUnit launcher jar not cached); resolved by running online, which a reviewer will do too | `pom.xml` |
| One **private lock object** with `synchronized` blocks, instead of `synchronized` methods as DESIGN §10 first said | AI decision while coding — **it edited the design** to match: outside code cannot take the lock | | `CourseOfferingService`, DESIGN §10 |
| Results (immutable records) instead of exceptions for request problems; `fillSeats()` as the single place promotion is decided | Per the design (T5, §8.3) | | `CourseOfferingService`, result types |
| Test support: a `Fixture` that re-checks invariants after every operation, plus an `Invariants` helper | AI proposal — accepted | | `Fixture`, `Invariants` |
| Concurrency tests: 8–64 threads released together by a latch, each test repeated 5–20 times, plus a live observer thread checking snapshots | AI proposal — accepted | | `ConcurrencyTest` |
| CLI as a thin adapter; the §4 worked example as a runnable script | Per the design | | `Cli`, `examples/` |

**Verification:** Compiles with no warnings under `-Xlint:all -Werror`. The first full run passed all 266 tests. **A first-run pass is not evidence by itself** (the AI wrote both the code and the tests), which is why Entry 8 exists.

## Entry 7 — Mutation checking: do the tests actually catch bugs?

**Prompt:** none typed. The AI chose this under my "be very careful" instruction, and it implements item 3 of DESIGN §14, which I had already accepted.

**What the AI did:** Wrote `scripts/mutation_check.py`. It checks that the baseline is green, then for each of 23 deliberate bugs edits the source, runs `mvn test`, records whether the suite failed, and restores the original. 20 mutations were written first; three more were added after the independent review (Entry 9), each reversing one of its fixes.

**Problems found in the verification itself, and what was done:**

| What went wrong | What the AI did |
|-----------------|-----------------|
| The first run's "remove the lock" mutation did not compile, so the most important concurrency check had not run | Rewrote it to lock on a fresh object each call (compiles, gives no mutual exclusion) |
| The script, running on Windows, rewrote the line endings of three source files | Detected by comparing checksums against a backup taken *before* the run; confirmed the only difference was line endings; restored byte-for-byte; changed the script to read and write bytes |
| The rerun reported the lock mutation as "caught, 0 failing tests", which looked wrong | Did not accept it. Ran the mutation by hand: **81 of 155 concurrency runs failed** (27 failures, 54 errors); the script's output parser was at fault and was fixed |
| The reviewer (Entry 9) pointed out any Maven failure counted as "caught" | The script now reports UNKNOWN unless a failing test is actually named |

**Final result (23 of 23 caught; sources verified byte-identical afterwards).** "Failing" is the number of distinct failing test methods in that run.

| ID | Deliberate bug | Result | Failing | First failing test |
|----|----------------|--------|---------|--------------------|
| M01 | Promote LIFO instead of FIFO (iterate the queue from the back) | CAUGHT | 17 | `CliTest.workedExampleFromTheDesignProducesExactlyTheDocumentedTranscript` |
| M02 | Remove the capacity check (a seat is always free) | CAUGHT | 43 | `CliTest.workedExampleFromTheDesignProducesExactlyTheDocumentedTranscript` |
| M03 | Promote without checking eligibility | CAUGHT | 27 | `CliTest.workedExampleFromTheDesignProducesExactlyTheDocumentedTranscript` |
| M04 | A repeated/unregistered drop evicts someone (frees a seat it should not) | CAUGHT | 7 | `ConcurrencyTest.manyThreadsDroppingTheSameLearnerFreeOneSeatAndPromoteExactlyOne` |
| M05 | Do not run the promotion pass before a new learner enrolls | CAUGHT | 5 | `CliTest.workedExampleFromTheDesignProducesExactlyTheDocumentedTranscript` |
| M06 | Do not run the promotion pass for a repeat request from a waitlisted learner | CAUGHT | 4 | `DirectoryEdgeCasesTest.aRepeatRequestFromAWaitlistedLearnerRunsThePassAndMayPromoteSomeoneElse` |
| M07 | Enroll an ineligible learner directly when a seat is free | CAUGHT | 9 | `CliTest.workedExampleFromTheDesignProducesExactlyTheDocumentedTranscript` |
| M08 | Skip-and-REMOVE: delete an ineligible waiter when passed over | CAUGHT | 25 | `CliTest.workedExampleFromTheDesignProducesExactlyTheDocumentedTranscript` |
| M09 | Block at the head: stop the pass at the first ineligible waiter | CAUGHT | 12 | `CliTest.workedExampleFromTheDesignProducesExactlyTheDocumentedTranscript` |
| M10 | Remove the lock (each call locks a fresh object) | CAUGHT | 7 | `ConcurrencyTest.manyThreadsEnrollingDistinctLearnersNeverExceedCapacity` |
| M11 | Waitlist positions start at 0 | CAUGHT | 12 | `CliTest.workedExampleFromTheDesignProducesExactlyTheDocumentedTranscript` |
| M12 | Leaving the waitlist does not remove the learner | CAUGHT | 5 | `DropTest.leavingTheQueueTwiceIsNotRegisteredTheSecondTime` |
| M13 | Learner IDs are not trimmed | CAUGHT | 14 | `CliTest.invalidStartupValuesExitWithTwoAndNeverStartTheSession` |
| M14 | Do not reject unknown learners on enroll | CAUGHT | 6 | `CliTest.completingForAnUnknownLearnerIsAnErrorNotACrash` |
| M15 | Prerequisites use OR instead of AND | CAUGHT | 3 | `EnrollmentTest.learnerMustHaveEveryPrerequisiteNotJustSome` |
| M16 | Dropping an enrolled learner does not run the promotion pass | CAUGHT | 19 | `CliTest.workedExampleFromTheDesignProducesExactlyTheDocumentedTranscript` |
| M17 | `processWaitlist` does nothing | CAUGHT | 8 | `CliTest.processCommandPromotesAnEligibleWaiter` |
| M18 | Duplicate enroll of an enrolled learner is not detected | CAUGHT | 8 | `CliTest.duplicateAndRepeatedRequestsShowClearResults` |
| M19 | Duplicate enroll of a waitlisted learner is not detected | CAUGHT | 7 | `ConcurrencyTest.manyThreadsEnrollingTheSameLearnerOnAFullCourseCreateOneWaitlistEntry` |
| M20 | Eligibility is never re-read at promotion | CAUGHT | 30 | `CliTest.workedExampleFromTheDesignProducesExactlyTheDocumentedTranscript` |
| M21 | A failing directory is not absorbed | CAUGHT | 2 | `DirectoryEdgeCasesTest.directoryFailureDuringADropStillReturnsDroppedAndNeverPromotesOnUnreadableData` |
| M22 | A new learner's eligibility is read before the promotion pass (stale) | CAUGHT | 1 | `DirectoryEdgeCasesTest.aNewLearnersEligibilityIsReadAfterThePromotionPass` |
| M23 | An already-enrolled learner whose record vanished is reported UNKNOWN | CAUGHT | 2 | `DirectoryEdgeCasesTest.anEnrolledLearnerWhoseRecordVanishesIsStillReportedAsAlreadyEnrolled` |

Not covered by this check (so stated plainly): the mutations are ones the AI thought of but instructed by the candidate to check, so a bug it did not think of could still slip through; and the concurrency tests detect a missing lock probabilistically (in the manual M10 run about half of the repeated runs failed), not with certainty on every single run.

## Entry 8 — Independent review by a separate AI reviewer

**Prompt:** not typed by me. The AI delegated the review to a fresh AI reviewer (a subagent), written by the AI. Summary of the brief it was given: *act as an independent code reviewer; read the code, tests, `DESIGN.md` and the assessment brief; do not trust the doc or the tests as proof; look for correctness, thread-safety, uncovered edge cases, weak tests and doc/code mismatches; report only things verified by reading or experiment, with a concrete failing scenario; never modify the project (experiment on a scratch copy only).* The reviewer was **not given the AI's own conclusions**.

**What the reviewer found:** no HIGH correctness bug in capacity, uniqueness, FIFO, eligibility or locking; it independently confirmed the lock mutation is genuinely caught. It reported 11 findings, mostly in documentation, deliverables and edge-case behaviour. I (via the AI) checked each one before acting.

| # | Finding (summary) | Decision | What changed |
|---|-------------------|----------|--------------|
| 1 | This record was unfinished (no entries for coding, tests, mutation, review) | **Accepted** | Entries 6–10 added |
| 2 | README linked to a missing `docs/LIMITATIONS.md` | **Accepted** | File created |
| 3 | A directory exception during `drop` lost the drop result and left a seat free (reproduced by the reviewer) | **Accepted — code fix** | Promotion pass now **fails closed**: an unreadable record is treated as ineligible and skipped, the drop still returns `DROPPED`; test + mutation M21 |
| 4 | A "duplicate" enroll from a waitlisted learner can promote *other* learners, contradicting DESIGN I6/R5 | **Accepted — doc fix** (behaviour is right) | R5 and I6 reworded with an explicit exception; a test pins it |
| 5 | Results include other learners' IDs (information leak if exposed) | **Rejected as a code change** — deliberate: the service has no notification channel, so it returns who must be told | Documented in `LIMITATIONS.md` #10 |
| 6 | DESIGN claimed all invariants are checked after every operation; the helper checks only I1, I2, I4, I5 | **Accepted** | DESIGN §9 now states exactly what is checked where |
| 7 | An eligible learner behind an ineligible one is told "position 2" though their effective turn is earlier | **Rejected as a code change** — it follows my decision W3 | Documented in `LIMITATIONS.md` #1 |
| 8 | A new learner's eligibility was read *before* the promotion pass and could be stale | **Accepted — code fix** | Now read *after* the pass; test + mutation M22 |
| 9 | The mutation script counted any Maven failure as "caught" | **Accepted** | Script reports UNKNOWN unless a failing test is named |
| 10 | Test quality: a CLI test was misnamed; a relative path would break outside Maven; the storm test's seed was never logged; loose `contains` checks | **Accepted** | Test renamed; path uses `basedir`; seed fixed per repetition; the worked-example test now compares the whole transcript to a golden file I checked by hand against DESIGN §4 |
| 11 | Nits: `strip()` does not remove a non-breaking space; the status table omitted `status`; an enrolled learner whose record vanished was called "unknown" | **Accepted** — docs updated; check order changed so a registered learner is never "unknown"; test + mutation M23 | DESIGN R1, §7, §8.1; `LIMITATIONS.md` #4 |

**Verification after the fixes:** full clean build and tests (Entry 10), and the mutation check re-run with three mutations added that reverse fixes 3, 8 and 11 (Entry 8: 23 of 23 caught).

## Entry 9 — Final verification evidence

Commands run on the code as it stood at the end of the review fixes (`mvn -B clean test`, then the CLI). **A later fix (Entry 11) raised the total to 276 tests; the figures below are from before it.**

```
Tests run: 15  CliTest
Tests run: 155 ConcurrencyTest (repeated multi-threaded runs)
Tests run: 7   DirectoryEdgeCasesTest
Tests run: 17  DropTest
Tests run: 18  EnrollmentTest
Tests run: 11  InMemoryLearnerDirectoryTest
Tests run: 13  OfferingTest
Tests run: 4   ResultTypesTest
Tests run: 33  WaitlistPolicyTest
Tests run: 273, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

- The worked example run through the real CLI (`java -cp target/classes com.example.waitlist.Cli --course C-201 --capacity 2 --prereq C-101 < examples/worked-example.txt`) produced output identical to `examples/worked-example.expected.txt`, which was checked by hand against the six steps in DESIGN §4.
- `Cli --course C-201 --capacity 0` printed `error: capacity must be at least 1 but was 0` and exited with code 2.
- Mutation check: 23 of 23 caught (Entry 8). Source files confirmed byte-identical to the pre-run copy afterwards.

## My own review checklist

Ticked boxes are things I have done myself. Leave unticked anything I have not.

- [x] I read `docs/DESIGN.md` end to end and can explain §2.1 (my reading of criteria 2 and 4), §4 (the policy) and §8 (behaviour).
- [x] I re-read the assessment PDF against DESIGN §2 and nothing is missing.
- [x] I ran `mvn test` myself and saw BUILD SUCCESS.
- [x] I ran the worked example and `examples/behaviour-check.txt` through the CLI myself and compared the output with the `.expected.txt` files (README, "Check the behaviour yourself").
- [x] I read `CourseOfferingService.java` and can explain `fillSeats()` and why it is the only place promotion is decided.
