# Course Waitlist — Design Specification

**Scope:** enrollment, dropping and FIFO waitlist promotion for **one course offering**.
**Stack:** Java 21, Maven, JUnit 5. In-memory store. Thin command-line adapter.
**Status:** design agreed before implementation. Sections 3 and 4 record the assumptions and the central policy decision that the rest of the design follows from.

---

## 1. Purpose and scope

This is a bounded, reliable service slice, not a registration platform.

**In scope:** `enroll`, `drop`, waitlist promotion for a single offering; a prerequisite eligibility rule; clear results for invalid and duplicate requests; automated tests; a small CLI to exercise it by hand.

**Out of scope (per the assessment brief):** frontend, course catalog, payments, identity integration, multi-term registration, deployment, a new database, a configurable policy engine, separate greenfield / brownfield / ambiguous scenarios.

**Starter project:** none was supplied (confirmed by the candidate; no rubric file either). The brief's fallback therefore applies: *a small service or command-line prototype with an in-memory store*. There is consequently no existing data model, persistence layer, test convention or locking pattern to preserve (relevant to acceptance criterion 6, see §10).

---

## 2. Requirements and how they are interpreted

| AC | Requirement (from the brief) | Interpretation / where addressed |
|----|------------------------------|----------------------------------|
| 1 | Enrollment succeeds when capacity remains **and** the learner satisfies the prerequisite rule. | §8.1 row 5a. Eligibility rule: §3 (P1–P6). |
| 2 | *"When full, an eligible learner joins the waitlist once; duplicate enrollment requests do not create duplicate records."* | §2.1, §8.1. Joining is idempotent: one record per learner. |
| 3 | Dropping an enrolled learner opens a seat and promotes the earliest eligible waitlisted learner per the documented policy. | §4, §8.2, §8.3. |
| 4 | An ineligible learner is not enrolled or promoted; the skip/retain policy is applied consistently. | §4 (policy), §8.3 (single code path), §9 (invariants I4, I5). |
| 5 | Invalid requests and duplicate drops return clear results without corrupting state. | §7 (statuses), §8.1, §8.2, invariant I6. |
| 6 | Tests for: capacity available, full, duplicates, FIFO promotion, prerequisite failure, invalid/repeated drops; concurrency test where practical. | §13. |
| 7 | Use AI; record prompts, responses, accept/edit/reject, verification. | `docs/AI_USAGE_RECORD.md`, §14. |

### 2.1 Interpretation of criteria 2 and 4 (the central reading)

Criterion 2 says what an **eligible** learner experiences when the course is full: they join the waitlist, exactly once. Our design satisfies that literally.

Criterion 2 does **not** say that an *ineligible* learner must be turned away. Criterion 4 points the other way: it says an ineligible learner is "not enrolled or promoted" and requires a documented "skipping or retaining" policy. A policy for *retaining* ineligible learners only makes sense if they can be in the queue. The brief also asks what happens "when an ineligible learner reaches the front of the queue", which presupposes that this can happen as an ordinary case.

**Adopted reading: eligibility gates *enrollment and promotion*, not *queue membership*.**
A learner who is not eligible may wait; they are never enrolled or promoted while ineligible.

> Risk acknowledged: a reviewer who reads "eligible" in criterion 2 as an entry gate would expect ineligible learners to be rejected. This document states the interpretation explicitly and bases it on criterion 4, so it is a documented assumption, not an oversight.

---

## 3. Assumptions

### Prerequisites

| ID | Assumption |
|----|------------|
| P1 | An offering has a **set of prerequisite course IDs** (possibly empty). A learner has a set of **completed course IDs**. |
| P2 | A learner is **eligible iff every prerequisite is in their completed set** (AND semantics). An empty prerequisite set makes everyone eligible. |
| P3 | Not modelled (listed as limitations): OR-groups, minimum grades, co-requisites, expiry of completions, exemptions/overrides. |
| P4 | Learner records come from a small in-memory **`LearnerDirectory`**; no identity integration. A learner who is not in the directory is **unknown**. |
| P5 | **Eligibility is evaluated from current directory data each time it matters** — when a learner requests enrollment and again when a promotion decision is made. It is never cached or snapshotted at join time, because a waiting learner's records can change. |
| P6 | Completions are never revoked in this slice. A learner who was eligible when enrolled **stays enrolled** if their records later change. |

### Waitlist

| ID | Assumption |
|----|------------|
| W1 | There is **one FIFO waitlist** per offering. Order is the order in which the service *accepted* the request (insertion order under the lock). No wall-clock timestamps, so there are no ties. |
| W2 | **Ineligible learners may join and remain on the waitlist** (§2.1). Seats being free does not change this: an ineligible learner is never enrolled directly. |
| W3 | Waitlist position is **1-based and counts every entry, ineligible ones included**. "The top of the queue" is position 1. |
| W4 | **Skip over, retain position** (§4). Promotion passes over ineligible waiters without removing them or changing their position. |
| W5 | Promotion is **automatic and synchronous**, in the same atomic step as the event that triggered it. No offer window, acceptance step or expiry. |
| W6 | Each free seat promotes **at most one** learner. Capacity is a fixed integer ≥ 1. |
| W7 | The waitlist is **unbounded**. |
| W8 | A learner has **at most one active registration**: enrolled **or** waitlisted, never both, never twice. |
| W9 | "A learner may enroll only once" is read as *one active registration at a time*. After dropping, a learner **may enroll again**; if the course is full they join the **back** of the queue. |

### Requests

| ID | Assumption |
|----|------------|
| R1 | Learner IDs must be non-null and non-blank. They are trimmed with Java's `String.strip()` (which removes Unicode whitespace as defined by `Character.isWhitespace`; a non-breaking space is *not* removed) and then compared exactly (case-sensitive). |
| R2 | A learner not in the directory is rejected on `enroll` with `UNKNOWN_LEARNER` (distinct from "ineligible"). |
| R3 | `drop` does not consult the directory: a learner who is neither enrolled nor waitlisted gets `NOT_REGISTERED` (this covers repeated drops, never-registered learners and unknown learners). |
| R4 | Dropping a **waitlisted** learner removes them from the queue (`LEFT_WAITLIST`); no seat changes. |
| R5 | **Rejected and no-op requests never mutate state** (invalid, unknown, already-enrolled, not-registered). **One deliberate exception:** a repeat `enroll` from a learner who is *already waitlisted* runs the promotion pass (§8.1 row 4), which may legitimately promote *other* eligible waiters. That request still creates no duplicate record for the requester. |
| R6 | Misconfiguration (blank course ID, capacity < 1, a course listing itself as its own prerequisite, blank prerequisite) throws `IllegalArgumentException` at construction. Request-level problems never throw; they return a result. |

---

## 4. Core policy: "skip over, retain position"

> **Decided by the candidate.** An ineligible learner who asks to enroll waits in the queue, even if seats are free. They are never enrolled or promoted while ineligible. When a seat is available, the **next *eligible* learner takes precedence**. The ineligible learner **keeps their place** and is promoted when a seat is available *and* they have become eligible. An ineligible learner who is at the top of the queue is told: *you are next, but only if you make yourself eligible.*

### Worked example

Offering C-201, capacity 2, prerequisite C-101. Learner D has not completed C-101.

| Step | Event | Outcome | Queue after | Enrolled after |
|------|-------|---------|-------------|----------------|
| 1 | A requests | `ENROLLED` | — | A |
| 2 | D requests (seat free, D ineligible) | `WAITLISTED`, position 1, message: missing C-101 | D | A |
| 3 | B requests | Fill pass skips D (ineligible, retained); B takes the seat → `ENROLLED` | D | A, B |
| 4 | E requests (course full) | `WAITLISTED`, position 2 | D, E | A, B |
| 5 | A drops | Seat opens. D is first but ineligible → skipped, retained. E promoted. Result lists D under `skipped`. | D | B, E |
| 6 | D completes C-101; F requests (full); B drops | Queue is D, F. D is now eligible and **ahead of F** → D promoted. | F | E, D |

### Alternatives considered

| Option | Behaviour | Decision |
|--------|-----------|----------|
| **Chosen: skip over, retain position** | Pass over ineligible waiters; they stay in place and can be promoted later in their original order. | ✅ Matches "earliest *eligible*" (AC3), AC4's "skipping or retaining", and the brief's "ineligible learner reaches the front" case. |
| Reject ineligible learners at the door | Ineligible learners never enter the queue. | ❌ Rejected by the candidate. Then "ineligible at the front" could arise only if data changed after joining. |
| Skip **and remove** | Ineligible waiter deleted when passed over. | ❌ A hidden, irreversible loss of position caused by someone else's drop; wrong if ineligibility is transient. |
| Block at the head | No one is promoted until the front learner is eligible. | ❌ Contradicts "earliest eligible" (AC3) and strands free seats. |

**Consistency (AC4):** a single method, `fillSeats()` (§8.3), is the *only* code that decides who is promoted. Every trigger (drop, enroll, `processWaitlist`) goes through it, so the policy cannot diverge between paths.

---

## 5. Service boundary and structure

```
 CLI (stdin commands)         tests (JUnit 5)
        │                            │
        └─────────────┬──────────────┘
                      ▼
            CourseOfferingService          ← the service boundary; in-process Java API
        (one offering, one lock, all state)
                      │ reads only
                      ▼
               LearnerDirectory            ← port (interface); in-memory implementation
```

- **Boundary:** `CourseOfferingService` owns *all* enrollment and waitlist state for one offering. Nothing else mutates it.
- **`LearnerDirectory`** is a read-only port from the service's point of view (completed courses by learner). It never calls back into the service.
- **CLI** is a thin adapter: parse a command, call the service, print the result. No business logic.
- **No HTTP layer.** The brief allows "a small service or command-line prototype"; an HTTP framework would add infrastructure without adding evidence of correctness.

Package `com.example.waitlist`:
`Offering`, `LearnerDirectory`, `InMemoryLearnerDirectory`, `CourseOfferingService`, `Status`, `RegistrationResult`, `SkippedLearner`, `PromotionReport`, `OfferingSnapshot`, `Cli`, plus the package-private helper `Ids` (trimming/blank checks).

---

## 6. Data model

**`Offering`** (immutable): `courseId`, `capacity` (≥ 1), `prerequisites` (immutable set of course IDs).

**`LearnerDirectory`**: `Optional<Set<String>> completedCourses(String learnerId)`; empty `Optional` = unknown learner. The in-memory implementation adds `register(learnerId, completed…)` and `markCompleted(learnerId, courseId)` (used by tests and the CLI to simulate a learner becoming eligible). It is thread-safe (concurrent map, immutable sets replaced on update).

**Service state** (guarded by the service lock):

| Field | Type | Purpose |
|-------|------|---------|
| `enrolled` | `LinkedHashSet<String>` | learners holding a seat; `size() ≤ capacity` |
| `waitlist` | `LinkedHashSet<String>` | queue in acceptance order; O(1) membership, ordered iteration |

A learner appears in at most one of the two sets (W8). No separate records are kept, so duplicate records cannot exist by construction.

---

## 7. API and results

```java
RegistrationResult enroll(String learnerId);
RegistrationResult drop(String learnerId);
PromotionReport    processWaitlist();          // re-run the fill step; for "eligibility changed" events and the CLI
RegistrationResult status(String learnerId);   // read-only
OfferingSnapshot   snapshot();                 // read-only, consistent view
```

**`Status`**

| Status | Returned by | Meaning |
|--------|-------------|---------|
| `ENROLLED` | enroll, status | Holds a seat (including "just promoted from the waitlist by this call"). |
| `WAITLISTED` | enroll, status | Newly added to the queue. |
| `ALREADY_ENROLLED` | enroll | Duplicate request; nothing changed. |
| `ALREADY_WAITLISTED` | enroll | Duplicate request; nothing changed. Carries position and message. |
| `UNKNOWN_LEARNER` | enroll | Learner not in the directory. |
| `INVALID_REQUEST` | enroll, drop, status | Null/blank learner ID. |
| `DROPPED` | drop | Seat released; promotion pass ran. |
| `LEFT_WAITLIST` | drop | Removed from the queue. |
| `NOT_REGISTERED` | drop, status | Neither enrolled nor waitlisted (repeated or never-registered drop). |

**`RegistrationResult`** (immutable record): `status`, `learnerId`, `message`, `waitlistPosition` (0 if not waitlisted), `missingPrerequisites` (sorted), `promoted` (learner IDs promoted during this call), `skipped` (`SkippedLearner`s passed over during this call).

**`SkippedLearner`**: `learnerId`, `missingPrerequisites`, `message`.
**`PromotionReport`**: `promoted`, `skipped`.

### Messages (delivered as data; actual notification is out of scope)

| Situation | Message |
|-----------|---------|
| Waitlisted, eligible | `Course is full. You are on the waitlist at position N.` |
| Waitlisted, ineligible, **position 1** | `You are first in the waitlist, but you can be enrolled only once you complete: C-101. Until then, eligible learners behind you are offered open seats first.` |
| Waitlisted, ineligible, position > 1 | `You are on the waitlist at position N but cannot be promoted until you complete: C-101.` |
| Waitlisted, eligible, but a seat is free (only visible via `status()` after the directory changed and before the next promotion pass) | `A seat is available and you are eligible. You are at position N and will be enrolled when the waitlist is next processed.` |
| In `skipped` of a pass | `A seat was available and you were considered for it, but you are not eligible. Your place in the waitlist is kept. Complete: C-101 to be considered for the next opening.` |
| Learner record cannot be found (defensive, see §8.3) | `Your learner record could not be verified, so you cannot be promoted until it is.` |

Multiple missing prerequisites are listed sorted and comma-separated (`C-101, C-103`).

---

## 8. Behaviour specification

All operations run under the service lock (§10). "Fill" means `fillSeats()` (§8.3).

### 8.1 `enroll(learnerId)` — checks evaluated in this order

| # | Condition | Result | State change |
|---|-----------|--------|--------------|
| 1 | ID null or blank | `INVALID_REQUEST` | none |
| 2 | Already enrolled | `ALREADY_ENROLLED` | none (no fill) |
| 3 | Already waitlisted | Run fill. If this learner was promoted → `ENROLLED`; otherwise `ALREADY_WAITLISTED` | only legitimate promotions from the fill (see R5) |
| 4 | Not in directory (and not already registered) | `UNKNOWN_LEARNER` | none, and no fill |
| 5 | New learner | Run fill **first** (so a now-eligible waiter cannot be overtaken), then read the newcomer's eligibility (so it is as current as the waiters'), then: | |
| 5a | – seat free **and** learner eligible | `ENROLLED` | add to `enrolled` |
| 5b | – otherwise (full, **or** ineligible) | `WAITLISTED` (position = queue size) | append to `waitlist` |

A learner who already holds a place (rows 2–3) is never reported as `UNKNOWN_LEARNER`, even if the directory has since lost their record: "unknown" applies only to someone trying to register for the first time.
Row 3 makes a repeat request from a waitlisted learner a natural moment to re-evaluate them, without ever creating a second record.
If the directory itself fails while looking up a brand-new learner (row 4), the exception propagates **before anything is changed**.
After fill, a free seat with a non-empty queue means **every** waiter is ineligible (or unreadable, §8.3), so an eligible newcomer taking the seat (row 5a) does not violate FIFO (example step 3).

### 8.2 `drop(learnerId)`

| # | Condition | Result | State change |
|---|-----------|--------|--------------|
| 1 | ID null or blank | `INVALID_REQUEST` | none |
| 2 | Enrolled | `DROPPED`, then fill; result carries `promoted` and `skipped` | remove from `enrolled`, then fill |
| 3 | Waitlisted | `LEFT_WAITLIST` | remove from `waitlist` |
| 4 | Otherwise | `NOT_REGISTERED` | none |

A repeated drop reaches row 4: it frees no seat and promotes nobody (I7).

### 8.3 `fillSeats()` — the only place promotion is decided

```
promoted = []; skipped = []
for waiter in waitlist, front to back:
    if enrolled.size() == capacity: stop
    missing = prerequisites − completedCourses(waiter)       // current data, evaluated once
    if missing is empty:
        remove waiter from waitlist; add to enrolled; promoted += waiter
    else:
        skipped += (waiter, missing)                          // stays exactly where it is
return (promoted, skipped)
```

- One pass, front to back; each waiter is evaluated **at most once** per pass, so one pass cannot see two different answers for the same learner.
- Eligible waiters are promoted in queue order → **FIFO among eligible learners**.
- Ineligible waiters are passed over without being touched → **retained position**.
- `skipped` contains the ineligible waiters examined before the pass stopped. If the pass stops because seats ran out, later waiters are not examined and not reported.
- A waiter the directory cannot resolve is treated defensively as **ineligible** and is never promoted, even if the offering has no prerequisites (the service only admits known learners and the in-memory directory never removes them, so this guards a future directory implementation). It is reported in `skipped` with the "could not be verified" message.
- Each promotion is two in-memory set operations with no failure point in between.
- **Fails closed on directory problems.** If the directory throws while a waiter is being evaluated, that waiter is treated like an unresolved record: ineligible, reported in `skipped`, keeps their place, and is **never promoted on data that could not be read**. The pass completes, so the `drop` that triggered it still returns `DROPPED` (it is never lost), and `processWaitlist()` can be re-run once the directory recovers. While the directory is down I5 may not hold; that is the price of not promoting on unverifiable data. (Found in the independent code review; see the AI record.) Nothing is logged: there is no logging infrastructure in this slice, so an operator would not see the failure — see the limitations.

### 8.4 `processWaitlist()`
Runs fill and returns the report. Used when eligibility changes outside the service (e.g. `markCompleted` while a seat is free) — nothing else would trigger promotion until the next enroll/drop.

### 8.5 `status(learnerId)`
Read-only. `ENROLLED`, `WAITLISTED` (with position, missing prerequisites, and the §7 message — this is how a head-of-queue ineligible learner can ask "where am I?"), or `NOT_REGISTERED`.

---

## 9. Invariants

How each is checked (precisely, so the claim matches the tests):
- **I1, I2, I4, I5** are checked by the `Invariants` test helper after every `enroll`, `drop` and `processWaitlist` made through the test `Fixture`, and on live snapshots in the concurrency tests. I4 is checked as "eligible *now*", which is equivalent only because the in-memory test directory never revokes a completion; tests that revoke a record (`WaitlistPolicyTest`, `DirectoryEdgeCasesTest`) assert the behaviour directly instead.
- **I3** (queue order) is asserted per test by comparing the waitlist with an expected sequence.
- **I6, I7** are asserted in targeted tests (a snapshot taken before a rejected or repeated request must equal the snapshot after).

| ID | Invariant |
|----|-----------|
| I1 | `enrolled.size() ≤ capacity`. |
| I2 | No learner appears twice in either collection, nor in both. |
| I3 | The waitlist is in acceptance order; entries are only ever removed, never reordered or re-added at the front. |
| I4 | No learner is enrolled unless they were eligible at the moment they were enrolled or promoted. |
| I5 | **After every operation that runs the promotion pass** (a drop of an enrolled learner, an enroll by a new or waitlisted learner, `processWaitlist`): if `enrolled.size() < capacity`, no waitlisted learner is eligible (per current directory data). A free seat never coexists with an eligible waiter. Requests that change nothing (invalid, unknown, duplicate-enrolled, not-registered, leaving the queue) do not run the pass, by R5. |
| I6 | Invalid, unknown, already-enrolled and not-registered requests leave state identical to before. (A repeat request from an already-*waitlisted* learner is the one exception, R5: it runs the promotion pass and may promote others, but never changes the requester's own record.) |
| I7 | A repeated or duplicate drop frees no seat and promotes nobody; each freed seat promotes at most one learner. |

I5 holds *as of the end of the operation*, assuming the directory did not change since the previous operation. If the directory changes (a learner completes a prerequisite), `processWaitlist()` or the next operation that runs the pass restores it. The tests reflect this: the test fixture checks I5 after every operation, and the one place a test changes the directory it calls `processWaitlist()` before checking.

---

## 10. Concurrency approach

- **No starter** exists, so there is no existing transaction or locking pattern to preserve (the brief's condition in AC6 does not apply). The design supplies its own.
- **One lock per offering:** every public operation of `CourseOfferingService` runs inside a `synchronized` block on a single **private** lock object (private so outside code cannot take it). Every read and write of `enrolled` and `waitlist` happens inside it, so each operation is atomic and operations are linearizable. Capacity, uniqueness and FIFO cannot be violated by interleaving.
- **FIFO under concurrency** means: order of lock acquisition. Two requests racing at the same instant are ordered by whichever acquires the lock first; this is the standard definition of arrival order for a single node.
- **No deadlock risk:** there is a single service lock, and the directory (which has its own thread-safe structures) never calls back into the service.
- **Why not finer-grained locking:** the critical sections are in-memory and tiny, and the scope is one offering. Correctness is worth more here than throughput.
- **Focused concurrency tests (§13):** many threads enrolling distinct eligible learners; many threads enrolling the *same* learner; many threads dropping the *same* learner; a mixed enroll/drop storm. Assertions are on counts and invariants, which are deterministic regardless of scheduling.

---

## 11. Persistence

In-memory only; state is lost on restart. This is allowed by the brief for the no-starter fallback. If a database were introduced later, `enroll`, `drop` and fill would run in one transaction holding a row lock on the offering (e.g. `SELECT … FOR UPDATE`), reproducing what the single lock does here. Not implemented (§15).

---

## 12. Key trade-offs

| ID | Decision | Benefit | Cost |
|----|----------|---------|------|
| T1 | Queue membership is **not** gated by eligibility; position is by request time. | Matches the policy the candidate chose; "ineligible at the front" is a first-class tested case; learners can hold a place while they complete prerequisites. | A learner can queue early and keep priority over later eligible arrivals once they become eligible (example step 6). Ineligible entries can pile up (no expiry). |
| T2 | Eligibility re-evaluated at promotion time (P5). | Never promotes on stale data. | A directory call per waiter per pass. |
| T3 | Fill runs before enroll (§8.1 row 5). | Prevents a newcomer overtaking a now-eligible waiter (I5). | O(queue length) per enroll in the worst case; fine at this scale. |
| T4 | Notification as **returned data**, not delivered messages. | Meets the "tell the learner" idea without building notification infrastructure (out of scope). | A caller must actually deliver the message. |
| T5 | Results, not exceptions, for request-level problems. | Clear, testable outcomes; state untouched. | Callers must inspect `status`. |
| T6 | Single lock, in-memory. | Simple, obviously correct. | Single process only; not horizontally scalable. |
| T7 | Re-enroll after drop → back of the queue (W9). | Simple, fair to those already waiting. | A returning learner loses any earlier position. |

---

## 13. Test strategy and traceability

JUnit 5, no mocking library. A test `Fixture` wraps the service and an in-memory directory so a learner can "complete" a prerequisite mid-test; every `enroll`, `drop` and `processWaitlist` made through it re-checks the invariants (§9) via the `Invariants` helper. Tests that must change eligibility in ways the in-memory directory does not allow (revoking a completion, removing a record) use a lambda directory.

Test classes: `EnrollmentTest`, `DropTest`, `WaitlistPolicyTest`, `ConcurrencyTest`, `DirectoryEdgeCasesTest` (a failing or changing directory; added after the independent review), `OfferingTest`, `InMemoryLearnerDirectoryTest`, `ResultTypesTest`, `CliTest`.

| AC | Tests (class → method) |
|----|------------------------|
| 1 | `EnrollmentTest`: `enrollsEligibleLearnerWhenSeatAvailable`, `enrollsUpToCapacityInRequestOrder`, `capacityOfOneAdmitsExactlyOneLearner`, `offeringWithoutPrerequisitesEnrollsAnyKnownLearner`, `learnerWithExtraCompletedCoursesIsEligible`, `learnerMustHaveEveryPrerequisiteNotJustSome`, `learnerIdsAreTrimmed`. `OfferingTest`: the prerequisite-rule tests. |
| 1, 4 | `WaitlistPolicyTest`: `ineligibleLearnerIsWaitlistedNotEnrolledEvenWhenSeatsAreFree`, `ineligibleLearnerOnFullCourseJoinsWaitlist`, `ineligibleLearnerBehindTheHeadGetsThePlainWaitMessage`, `messageListsEveryMissingPrerequisiteSorted`, `positionCountsIneligibleEntries` |
| 2 | `EnrollmentTest`: `eligibleLearnerOnFullCourseJoinsWaitlistOnce`, `waitlistPositionsFollowRequestOrder`, `duplicateEnrollWhileEnrolledReturnsAlreadyEnrolledAndChangesNothing`, `duplicateEnrollWhileWaitlistedCreatesNoSecondEntryAndKeepsPosition`, `manyRepeatedRequestsStillLeaveOneRecord`, `duplicateRequestIsNotConfusedByCaseOrWhitespace`. `ConcurrencyTest`: `manyThreadsEnrollingTheSameLearnerCreateOneRecord`, `…OnAFullCourseCreateOneWaitlistEntry` |
| 3 | `DropTest`: `dropPromotesTheEarliestWaiter`, `fifoOrderHoldsAcrossManyDrops`, `dropOutOfOrderStillPromotesInQueueOrder`, `eachFreedSeatPromotesExactlyOneLearner`, `droppingWithNobodyWaitingJustOpensTheSeat`, and the re-enroll tests (W9) |
| 4 | `WaitlistPolicyTest`: `eligibleNewcomerTakesFreeSeatAheadOfIneligibleWaiter`, `ineligibleHeadIsSkippedAndRetainedInPosition`, `skippedLearnerIsPromotedAheadOfLaterWaitersOnceEligible`, `skippedListStopsWhenSeatsRunOut`, `whenEveryWaiterIsIneligibleTheSeatStaysOpenAndEveryoneKeepsPlace`, `newcomerCannotOvertakeAWaiterWhoHasBecomeEligible` (I5), `repeatRequestFromAWaiterWhoBecameEligibleEnrollsThem`, the `processWaitlist…` tests, `severalFreeSeatsAreFilledInQueueOrder`, `samePolicyAppliesWhateverTriggersThePromotionPass` (one policy for every trigger), `eligibilityIsReevaluatedAtPromotionNotSnapshottedAtJoin`, `waiterWhoseRecordCannotBeFoundIsNeverPromotedEvenWithoutPrerequisites`, the `status…` and head-of-queue message tests |
| 5 | `EnrollmentTest`: `nullBlankAndWhitespaceIdsAreInvalidAndChangeNothing`, `unknownLearnerIsRejectedAndChangesNothing`. `DropTest`: `repeatedDropReturnsNotRegisteredAndPromotesNobody`, `dropOfNeverRegisteredLearnerChangesNothing`, `dropOfUnknownLearnerIsNotRegisteredAndChangesNothing`, `nullAndBlankDropIdsAreInvalidAndChangeNothing`, `waitlistedLearnerCanLeaveTheQueue`, `leavingTheQueueTwiceIsNotRegisteredTheSecondTime`. `OfferingTest`: configuration validation (R6). |
| 6 (concurrency) | `ConcurrencyTest` (each repeated 5–20 times, 8–64 threads released together by a latch): `manyThreadsEnrollingDistinctLearnersNeverExceedCapacity`, `ineligibleLearnersAreNeverEnrolledEvenWithPlentyOfSeats`, `manyThreadsDroppingTheSameLearnerFreeOneSeatAndPromoteExactlyOne`, `concurrentDropsOfDifferentLearnersPromoteEachWaiterOnce`, `promotionHonoursQueueOrderWhenAWaiterIsIneligible`, `mixedStormOfEnrollsDropsAndEligibilityChangesKeepsEveryInvariant` (with a live observer thread checking snapshots), `directoryChangesWhileEnrollingNeverLeaveAnEligibleWaiterBehindAFreeSeat` |
| Robustness | `DirectoryEdgeCasesTest`: `directoryFailureDuringADropStillReturnsDroppedAndNeverPromotesOnUnreadableData`, `directoryFailureWhenLookingUpANewLearnerThrowsBeforeChangingAnything`, `aNewLearnersEligibilityIsReadAfterThePromotionPass`, `anEnrolledLearnerWhoseRecordVanishesIsStillReportedAsAlreadyEnrolled`, `aRepeatRequestFromAWaitlistedLearnerRunsThePassAndMayPromoteSomeoneElse` (pins the R5 exception) |
| CLI | `CliTest`: the §4 worked example end to end, compared line by line with the golden transcript `examples/worked-example.expected.txt` (checked by hand against the §4 table); command parsing, error handling, startup-argument validation |

---

## 14. Verification plan for AI-assisted work

AI output is not trusted until checked. Planned independent verification, with results recorded in `docs/AI_USAGE_RECORD.md`:

1. **Spec check:** every acceptance criterion traced to a design section and a test (table in §2 and §13); re-read against the PDF text.
2. **Run the tests** with `mvn test` and record the output.
3. **Mutation checks** (`scripts/mutation_check.py`): deliberately break the code in 23 ways — reverse the FIFO order; remove the capacity check; skip the eligibility check at promotion; let a repeated drop evict someone; remove the fill-before-enroll step; enroll an ineligible learner directly; skip-and-remove instead of retain; block at the head; remove the lock; and more — and confirm the tests fail for each. The script restores the original code each time and confirms the baseline is green first.
4. **Independent review pass** of the AI-written code, with each finding recorded as accepted, edited or rejected.
5. **Manual CLI run** reproducing the §4 worked example end to end.

---

## 15. Limitations and follow-up risks

The final, implementation-checked list is in [`LIMITATIONS.md`](LIMITATIONS.md). The design-time summary:

- State is in memory only; restart loses everything. A real store needs transactional enroll/drop/promote.
- Single-process lock; no distributed concurrency.
- Eligibility changes are not event-driven. Someone must call `processWaitlist()` (or the next enroll/drop must occur) for a newly eligible learner to be promoted.
- Messages are returned, not delivered; no notification channel.
- Ineligible entries can accumulate and are never expired; there is no waitlist size limit.
- The directory is called while the lock is held. Fine for in-memory; a remote directory would need eligibility fetched outside the lock and re-validated.
- Prerequisite model is deliberately minimal (AND-only, no grades or exemptions).
- Priority is by request time, so early queueing by a not-yet-eligible learner can outrank later eligible arrivals once they qualify (T1).
- "FIFO under concurrency" is defined as lock-acquisition order, not client-observed time.

---

## 16. Setup and run (finalized in `README.md`)

Requires JDK 21 and Maven 3.6+. Run tests: `mvn test`. Run the CLI: see README.
