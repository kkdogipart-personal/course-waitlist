# Self-Test Guide

A step-by-step way to check, on your own machine, that the course-waitlist project builds, passes its tests and behaves as the acceptance criteria require. Allow about 30 minutes (the optional mutation check adds about 6).

Every "you should see" block in Part E was produced by running the real program, not typed by hand. If your output differs, that is worth investigating.

Commands are for **Windows PowerShell** run from the project folder. Git Bash / macOS / Linux equivalents are noted where they differ.

## Contents

- Part A — Check your tools
- Part B — Run the automated tests
- Part C — One-command behaviour check
- Part D — The design's worked example
- Part E — Interactive test cases (eight scenarios)
- Part F — Startup argument errors
- Part G — Prove the tests can fail (optional)
- Part H — Acceptance criteria checklist
- Part I — Troubleshooting
- Part J — Your results sheet

---

## Part A — Check your tools

```powershell
cd C:\Users\kkdogipart\projects\course-waitlist
java -version
mvn -v
```

You need **Java 21** (the first line of `java -version` should mention `21`) and **Maven 3.6.3 or newer**. The first `mvn` run downloads JUnit, so you need internet access once.

---

## Part B — Run the automated tests

```powershell
mvn test
```

Takes about 10 seconds. **A pass looks like this** (times will differ):

```text
Tests run: 18,  ... -- in com.example.waitlist.CliTest
Tests run: 155, ... -- in com.example.waitlist.ConcurrencyTest
Tests run: 7,   ... -- in com.example.waitlist.DirectoryEdgeCasesTest
Tests run: 17,  ... -- in com.example.waitlist.DropTest
Tests run: 18,  ... -- in com.example.waitlist.EnrollmentTest
Tests run: 11,  ... -- in com.example.waitlist.InMemoryLearnerDirectoryTest
Tests run: 13,  ... -- in com.example.waitlist.OfferingTest
Tests run: 4,   ... -- in com.example.waitlist.ResultTypesTest
Tests run: 33,  ... -- in com.example.waitlist.WaitlistPolicyTest
Tests run: 276, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

What each group covers:

| Test class | Covers |
|---|---|
| `EnrollmentTest` | Seats available, full course, duplicates, unknown and invalid learners (criteria 1, 2, 5) |
| `DropTest` | Drop, FIFO promotion, repeated and invalid drops, leaving the queue, re-enrolling (criteria 3, 5) |
| `WaitlistPolicyTest` | Ineligible learners wait, skip-over and keep position, no overtaking, `process`, messages (criteria 1, 4) |
| `ConcurrencyTest` | Many threads at once: capacity never exceeded, no duplicates, one promotion per freed seat (criterion 6) |
| `DirectoryEdgeCasesTest` | A failing or changing learner directory |
| `OfferingTest`, `InMemoryLearnerDirectoryTest`, `ResultTypesTest` | Configuration validation, the in-memory directory, immutable results |
| `CliTest` | The command-line program, including both example scripts compared to their expected output |

Run one group on its own:

```powershell
mvn test -Dtest=ConcurrencyTest
mvn test -Dtest=WaitlistPolicyTest
```

**Tick:** `Tests run: 276, Failures: 0, Errors: 0` and `BUILD SUCCESS`.

---

## Part C — One-command behaviour check

`examples\behaviour-check.txt` walks through every acceptance criterion; a comment above each step says what it proves. Run it and compare with the expected output:

```powershell
mvn -q -DskipTests compile
cmd /c "java -cp target\classes com.example.waitlist.Cli --course C-201 --capacity 1 --prereq C-101 < examples\behaviour-check.txt" > actual.txt
fc actual.txt examples\behaviour-check.expected.txt
```

You should see `FC: no differences encountered`. (Git Bash: `java -cp target/classes com.example.waitlist.Cli --course C-201 --capacity 1 --prereq C-101 < examples/behaviour-check.txt | diff - examples/behaviour-check.expected.txt`, which prints nothing when identical.)

Delete `actual.txt` afterwards. **Tick:** no differences.

---

## Part D — The design's worked example

The six-step example from `docs/DESIGN.md` section 4 (capacity 2, prerequisite C-101):

```powershell
Get-Content examples\worked-example.txt | java -cp target\classes com.example.waitlist.Cli --course C-201 --capacity 2 --prereq C-101
```

To compare it automatically:

```powershell
cmd /c "java -cp target\classes com.example.waitlist.Cli --course C-201 --capacity 2 --prereq C-101 < examples\worked-example.txt" > actual.txt
fc actual.txt examples\worked-example.expected.txt
```

The three `show` snapshots at the end of steps 4, 5 and 6 should read:

```text
enrolled (2/2): [A, B]      waitlist (2): [D, E]     <- D (ineligible) waits, B took the free seat
enrolled (2/2): [B, E]      waitlist (1): [D]        <- A dropped: D skipped but kept their place, E promoted
enrolled (2/2): [E, D]      waitlist (1): [F]        <- D completed the prerequisite and was promoted ahead of F
```

**Tick:** no differences, and the three snapshots match.

---

## Part E — Interactive test cases

How to do these: start the CLI with the command shown, then type the commands one at a time. Each one shows the exact output you should get and what it proves. Each scenario is a **fresh session** (nothing is saved between sessions). `show` prints who is enrolled and who is waiting at any moment; `quit` ends the session.

### Scenario 1 — Seats available, full course, duplicate requests

**Checks:** Acceptance criteria 1 and 2  
**Purpose:** A seat is given when one is free; once the course is full an eligible learner joins the waitlist exactly once; asking again never creates a second record.

Start the CLI:

```powershell
java -cp target\classes com.example.waitlist.Cli --course C-201 --capacity 2 --prereq C-101
```

It prints `course C-201: capacity 2, prerequisites [C-101]`. Now type each command below, one per line, pressing Enter after each. (In a real terminal your typed commands appear between the outputs; only the program's output is shown here.)

**1.** type: `learner A C-101`  
*Register A, who has completed the prerequisite C-101.*

```text
registered A (completed: [C-101])
```

**2.** type: `learner B C-101`  
*Register B (eligible).*

```text
registered B (completed: [C-101])
```

**3.** type: `learner C C-101`  
*Register C (eligible).*

```text
registered C (completed: [C-101])
```

**4.** type: `enroll A`  
*Capacity remains and A is eligible, so A is enrolled.*

```text
enroll A -> ENROLLED
  Enrolled in C-201.
```

**5.** type: `enroll A`  
*Duplicate request: nothing changes.*

```text
enroll A -> ALREADY_ENROLLED
  Already enrolled in C-201; nothing changed.
```

**6.** type: `enroll B`  
*Second seat taken.*

```text
enroll B -> ENROLLED
  Enrolled in C-201.
```

**7.** type: `show`  
*The course is now full (2/2).*

```text
enrolled (2/2): [A, B]
waitlist (0): []
```

**8.** type: `enroll C`  
*No seat left, C is eligible, so C joins the waitlist at position 1.*

```text
enroll C -> WAITLISTED (position 1)
  Course is full. You are on the waitlist at position 1.
```

**9.** type: `enroll C`  
*Duplicate request from a waitlisted learner: still position 1, no second entry.*

```text
enroll C -> ALREADY_WAITLISTED (position 1)
  Course is full. You are on the waitlist at position 1.
```

**10.** type: `show`  
*C appears in the waitlist exactly once.*

```text
enrolled (2/2): [A, B]
waitlist (1): [C]
```

**Check:**
- A and B are enrolled, C is waitlisted once, and the `show` lines read `enrolled (2/2): [A, B]` and `waitlist (1): [C]`.

Type `quit` to leave.

---

### Scenario 2 — FIFO promotion with several waiters

**Checks:** Acceptance criterion 3  
**Purpose:** Each freed seat goes to the earliest waiter, in order, one seat per promotion.

Start the CLI:

```powershell
java -cp target\classes com.example.waitlist.Cli --course C-201 --capacity 2 --prereq C-101
```

It prints `course C-201: capacity 2, prerequisites [C-101]`. Now type each command below, one per line, pressing Enter after each. (In a real terminal your typed commands appear between the outputs; only the program's output is shown here.)

**1.** type: `learner A C-101`  
*All five learners are eligible.*

```text
registered A (completed: [C-101])
```

**2.** type: `learner B C-101`

```text
registered B (completed: [C-101])
```

**3.** type: `learner C C-101`

```text
registered C (completed: [C-101])
```

**4.** type: `learner D C-101`

```text
registered D (completed: [C-101])
```

**5.** type: `learner E C-101`

```text
registered E (completed: [C-101])
```

**6.** type: `enroll A`

```text
enroll A -> ENROLLED
  Enrolled in C-201.
```

**7.** type: `enroll B`

```text
enroll B -> ENROLLED
  Enrolled in C-201.
```

**8.** type: `enroll C`  
*Course full: C joins the waitlist first.*

```text
enroll C -> WAITLISTED (position 1)
  Course is full. You are on the waitlist at position 1.
```

**9.** type: `enroll D`  
*D is second.*

```text
enroll D -> WAITLISTED (position 2)
  Course is full. You are on the waitlist at position 2.
```

**10.** type: `enroll E`  
*E is third.*

```text
enroll E -> WAITLISTED (position 3)
  Course is full. You are on the waitlist at position 3.
```

**11.** type: `show`  
*Enrolled A, B; waiting C, D, E in that order.*

```text
enrolled (2/2): [A, B]
waitlist (3): [C, D, E]
```

**12.** type: `drop A`  
*A leaves: the earliest waiter (C) is promoted, nobody else.*

```text
drop A -> DROPPED
  Dropped from C-201. Promoted from the waitlist: C.
  promoted: [C]
```

**13.** type: `drop B`  
*B leaves: the next waiter (D) is promoted.*

```text
drop B -> DROPPED
  Dropped from C-201. Promoted from the waitlist: D.
  promoted: [D]
```

**14.** type: `show`  
*Enrolled C, D; E is still waiting.*

```text
enrolled (2/2): [C, D]
waitlist (1): [E]
```

**15.** type: `drop C`  
*C leaves: E is promoted.*

```text
drop C -> DROPPED
  Dropped from C-201. Promoted from the waitlist: E.
  promoted: [E]
```

**16.** type: `show`  
*The waitlist is empty.*

```text
enrolled (2/2): [D, E]
waitlist (0): []
```

**Check:**
- Promotions happened in the order C, D, E, which is the order they asked in.
- Each `drop` promoted exactly one learner.

Type `quit` to leave.

---

### Scenario 3 — Prerequisite failure (two prerequisites)

**Checks:** Acceptance criteria 1 and 4  
**Purpose:** A learner must have completed *every* prerequisite. An ineligible learner waits but is never enrolled, even when seats are free.

Start the CLI:

```powershell
java -cp target\classes com.example.waitlist.Cli --course C-301 --capacity 3 --prereq C-101,C-102
```

It prints `course C-301: capacity 3, prerequisites [C-101, C-102]`. Now type each command below, one per line, pressing Enter after each. (In a real terminal your typed commands appear between the outputs; only the program's output is shown here.)

**1.** type: `learner P C-101`  
*P has only one of the two prerequisites.*

```text
registered P (completed: [C-101])
```

**2.** type: `learner Q C-101 C-102`  
*Q has both.*

```text
registered Q (completed: [C-101, C-102])
```

**3.** type: `learner R`  
*R has neither.*

```text
registered R (completed: [])
```

**4.** type: `enroll P`  
*Seats are free, but P is missing C-102, so P waits instead of being enrolled.*

```text
enroll P -> WAITLISTED (position 1)
  You are first in the waitlist, but you can be enrolled only once you complete: C-102. Until then, eligible learners behind you are offered open seats first.
  missing prerequisites: [C-102]
```

**5.** type: `enroll R`  
*R is missing both, and waits behind P (position 2). The `skipped: P` line appears because a seat is free, so every request re-checks the queue and passes over P (P keeps their place).*

```text
enroll R -> WAITLISTED (position 2)
  You are on the waitlist at position 2 but cannot be promoted until you complete: C-101, C-102.
  missing prerequisites: [C-101, C-102]
  skipped: P (missing [C-102]) - A seat was available and you were considered for it, but you are not eligible. Your place in the waitlist is kept. Complete: C-102 to be considered for the next opening.
```

**6.** type: `enroll Q`  
*Q is eligible and takes a free seat. P and R are skipped and keep their places.*

```text
enroll Q -> ENROLLED
  Enrolled in C-301.
  skipped: P (missing [C-102]) - A seat was available and you were considered for it, but you are not eligible. Your place in the waitlist is kept. Complete: C-102 to be considered for the next opening.
  skipped: R (missing [C-101, C-102]) - A seat was available and you were considered for it, but you are not eligible. Your place in the waitlist is kept. Complete: C-101, C-102 to be considered for the next opening.
```

**7.** type: `show`  
*Enrolled: only Q. Waiting: P then R.*

```text
enrolled (1/3): [Q]
waitlist (2): [P, R]
```

**8.** type: `status P`  
*P is at the front: the message says what must be completed.*

```text
status P -> WAITLISTED (position 1)
  You are first in the waitlist, but you can be enrolled only once you complete: C-102. Until then, eligible learners behind you are offered open seats first.
  missing prerequisites: [C-102]
```

**9.** type: `complete P C-102`  
*P completes the second prerequisite. Nothing happens by itself yet.*

```text
P completed C-102
```

**10.** type: `process`  
*Run the promotion pass: P is now eligible, so P is promoted. R is still ineligible and is skipped.*

```text
process -> promoted [P]
  skipped: R (missing [C-101, C-102]) - A seat was available and you were considered for it, but you are not eligible. Your place in the waitlist is kept. Complete: C-101, C-102 to be considered for the next opening.
```

**11.** type: `show`  
*Enrolled: Q, P. Waiting: R.*

```text
enrolled (2/3): [Q, P]
waitlist (1): [R]
```

**Check:**
- Nobody ineligible was ever enrolled.
- P was promoted only after completing C-102 and after `process`.

Type `quit` to leave.

---

### Scenario 4 — Skip over an ineligible learner, keep their place

**Checks:** Acceptance criterion 4 (the central policy)  
**Purpose:** When a seat opens, the earliest *eligible* waiter is promoted. An ineligible learner ahead of them is skipped, keeps position 1, and is promoted ahead of later waiters once they become eligible.

Start the CLI:

```powershell
java -cp target\classes com.example.waitlist.Cli --course C-201 --capacity 1 --prereq C-101
```

It prints `course C-201: capacity 1, prerequisites [C-101]`. Now type each command below, one per line, pressing Enter after each. (In a real terminal your typed commands appear between the outputs; only the program's output is shown here.)

**1.** type: `learner A C-101`  
*A, E and F are eligible. D is not.*

```text
registered A (completed: [C-101])
```

**2.** type: `learner D`

```text
registered D (completed: [])
```

**3.** type: `learner E C-101`

```text
registered E (completed: [C-101])
```

**4.** type: `learner F C-101`

```text
registered F (completed: [C-101])
```

**5.** type: `enroll A`  
*A takes the only seat.*

```text
enroll A -> ENROLLED
  Enrolled in C-201.
```

**6.** type: `enroll D`  
*D is ineligible: waits at position 1.*

```text
enroll D -> WAITLISTED (position 1)
  You are first in the waitlist, but you can be enrolled only once you complete: C-101. Until then, eligible learners behind you are offered open seats first.
  missing prerequisites: [C-101]
```

**7.** type: `enroll E`  
*E is eligible: waits at position 2, behind D.*

```text
enroll E -> WAITLISTED (position 2)
  Course is full. You are on the waitlist at position 2.
```

**8.** type: `show`  
*Waitlist: D then E.*

```text
enrolled (1/1): [A]
waitlist (2): [D, E]
```

**9.** type: `drop A`  
*Seat opens. D is first but ineligible: skipped, not removed. E, the earliest eligible waiter, is promoted.*

```text
drop A -> DROPPED
  Dropped from C-201. Promoted from the waitlist: E.
  promoted: [E]
  skipped: D (missing [C-101]) - A seat was available and you were considered for it, but you are not eligible. Your place in the waitlist is kept. Complete: C-101 to be considered for the next opening.
```

**10.** type: `show`  
*E is enrolled. D is still waiting.*

```text
enrolled (1/1): [E]
waitlist (1): [D]
```

**11.** type: `status D`  
*D keeps position 1 and is told it is next only once eligible.*

```text
status D -> WAITLISTED (position 1)
  You are first in the waitlist, but you can be enrolled only once you complete: C-101. Until then, eligible learners behind you are offered open seats first.
  missing prerequisites: [C-101]
```

**12.** type: `enroll F`  
*F is eligible but the course is full: F waits at position 2, behind D.*

```text
enroll F -> WAITLISTED (position 2)
  Course is full. You are on the waitlist at position 2.
```

**13.** type: `complete D C-101`  
*D completes the prerequisite.*

```text
D completed C-101
```

**14.** type: `drop E`  
*Seat opens. D is first in the queue and is now eligible, so D is promoted ahead of F.*

```text
drop E -> DROPPED
  Dropped from C-201. Promoted from the waitlist: D.
  promoted: [D]
```

**15.** type: `show`  
*D is enrolled. F is still waiting.*

```text
enrolled (1/1): [D]
waitlist (1): [F]
```

**Check:**
- D was never enrolled while ineligible, and never lost the place they had.
- F joined after D but D was promoted first once eligible.

Type `quit` to leave.

---

### Scenario 5 — A new arrival cannot overtake a waiter who has become eligible

**Checks:** Acceptance criteria 3 and 4 (fairness rule)  
**Purpose:** If a seat is free and a waiter has just become eligible, a newcomer must not take the seat ahead of them.

Start the CLI:

```powershell
java -cp target\classes com.example.waitlist.Cli --course C-201 --capacity 1 --prereq C-101
```

It prints `course C-201: capacity 1, prerequisites [C-101]`. Now type each command below, one per line, pressing Enter after each. (In a real terminal your typed commands appear between the outputs; only the program's output is shown here.)

**1.** type: `learner A C-101`  
*A and F are eligible. D is not.*

```text
registered A (completed: [C-101])
```

**2.** type: `learner D`

```text
registered D (completed: [])
```

**3.** type: `learner F C-101`

```text
registered F (completed: [C-101])
```

**4.** type: `enroll A`

```text
enroll A -> ENROLLED
  Enrolled in C-201.
```

**5.** type: `enroll D`  
*D waits.*

```text
enroll D -> WAITLISTED (position 1)
  You are first in the waitlist, but you can be enrolled only once you complete: C-101. Until then, eligible learners behind you are offered open seats first.
  missing prerequisites: [C-101]
```

**6.** type: `drop A`  
*Seat opens, but D is ineligible and is skipped: the seat stays free.*

```text
drop A -> DROPPED
  Dropped from C-201. No eligible learner was waiting; ineligible learners keep their place.
  skipped: D (missing [C-101]) - A seat was available and you were considered for it, but you are not eligible. Your place in the waitlist is kept. Complete: C-101 to be considered for the next opening.
```

**7.** type: `complete D C-101`  
*D becomes eligible while the seat is free. Nothing has promoted D yet.*

```text
D completed C-101
```

**8.** type: `enroll F`  
*F, an eligible newcomer, asks for the free seat. The service first lets D take it. F waits.*

```text
enroll F -> WAITLISTED (position 1)
  Course is full. You are on the waitlist at position 1.
  promoted: [D]
```

**9.** type: `show`  
*D is enrolled. F is waiting at position 1.*

```text
enrolled (1/1): [D]
waitlist (1): [F]
```

**Check:**
- F did not jump ahead of D; the output of step 8 shows `promoted: [D]` and F as `WAITLISTED (position 1)`.

Type `quit` to leave.

---

### Scenario 6 — Invalid and repeated requests change nothing

**Checks:** Acceptance criterion 5  
**Purpose:** Bad input, unknown learners and repeated drops return a clear result and leave the state alone.

Start the CLI:

```powershell
java -cp target\classes com.example.waitlist.Cli --course C-201 --capacity 1 --prereq C-101
```

It prints `course C-201: capacity 1, prerequisites [C-101]`. Now type each command below, one per line, pressing Enter after each. (In a real terminal your typed commands appear between the outputs; only the program's output is shown here.)

**1.** type: `learner A C-101`

```text
registered A (completed: [C-101])
```

**2.** type: `learner B C-101`

```text
registered B (completed: [C-101])
```

**3.** type: `enroll A`

```text
enroll A -> ENROLLED
  Enrolled in C-201.
```

**4.** type: `enroll B`  
*B waits.*

```text
enroll B -> WAITLISTED (position 1)
  Course is full. You are on the waitlist at position 1.
```

**5.** type: `show`  
*Take a note of this state: enrolled [A], waitlist [B].*

```text
enrolled (1/1): [A]
waitlist (1): [B]
```

**6.** type: `drop A`  
*A drops: B is promoted.*

```text
drop A -> DROPPED
  Dropped from C-201. Promoted from the waitlist: B.
  promoted: [B]
```

**7.** type: `show`  
*Take note of this state too: enrolled [B], waitlist []. Every request below must leave it unchanged.*

```text
enrolled (1/1): [B]
waitlist (0): []
```

**8.** type: `drop A`  
*Repeated drop: clear result, no second seat opened, nobody else promoted.*

```text
drop A -> NOT_REGISTERED
  Learner A is neither enrolled nor waitlisted for C-201; nothing changed.
```

**9.** type: `drop A`  
*Again — still nothing.*

```text
drop A -> NOT_REGISTERED
  Learner A is neither enrolled nor waitlisted for C-201; nothing changed.
```

**10.** type: `drop nobody`  
*Someone who was never registered.*

```text
drop nobody -> NOT_REGISTERED
  Learner nobody is neither enrolled nor waitlisted for C-201; nothing changed.
```

**11.** type: `enroll ghost`  
*A learner the system does not know.*

```text
enroll ghost -> UNKNOWN_LEARNER
  Learner ghost is not known; the request was ignored.
```

**12.** type: `status ghost`  
*Read-only lookup of an unregistered learner.*

```text
status ghost -> NOT_REGISTERED
  Learner ghost is neither enrolled nor waitlisted for C-201.
```

**13.** type: `enroll`  
*Missing learner ID: usage message, nothing changes.*

```text
error: usage: enroll <id>
```

**14.** type: `drop`  
*Same for drop.*

```text
error: usage: drop <id>
```

**15.** type: `bogus`  
*Unknown command: reported, the session continues.*

```text
error: unknown command 'bogus' (type help)
```

**16.** type: `complete ghost C-101`  
*Marking progress for a learner that does not exist is an error, not a crash.*

```text
error: unknown learner: ghost
```

**17.** type: `show`  
*Identical to the state after step 7: enrolled [B], waitlist [].*

```text
enrolled (1/1): [B]
waitlist (0): []
```

**Check:**
- Every rejected request printed a clear message, and the state after step 17 is the same as after step 7 (nothing was corrupted).
- The CLI splits input on spaces, so a blank learner ID cannot be typed; blank/null IDs are covered by the automated tests (`INVALID_REQUEST`).

Type `quit` to leave.

---

### Scenario 7 — Leaving the waitlist, and re-enrolling after a drop

**Checks:** Acceptance criteria 2, 3 and 5; assumptions W9 and R4 in the design  
**Purpose:** A waitlisted learner can leave the queue (no seat is freed). A learner who dropped can enroll again and, if the course is full, joins the back of the queue.

Start the CLI:

```powershell
java -cp target\classes com.example.waitlist.Cli --course C-201 --capacity 1 --prereq C-101
```

It prints `course C-201: capacity 1, prerequisites [C-101]`. Now type each command below, one per line, pressing Enter after each. (In a real terminal your typed commands appear between the outputs; only the program's output is shown here.)

**1.** type: `learner A C-101`

```text
registered A (completed: [C-101])
```

**2.** type: `learner B C-101`

```text
registered B (completed: [C-101])
```

**3.** type: `learner C C-101`

```text
registered C (completed: [C-101])
```

**4.** type: `enroll A`

```text
enroll A -> ENROLLED
  Enrolled in C-201.
```

**5.** type: `enroll B`  
*B waits at position 1.*

```text
enroll B -> WAITLISTED (position 1)
  Course is full. You are on the waitlist at position 1.
```

**6.** type: `enroll C`  
*C waits at position 2.*

```text
enroll C -> WAITLISTED (position 2)
  Course is full. You are on the waitlist at position 2.
```

**7.** type: `drop B`  
*B is waitlisted, so this means 'leave the queue'. No seat opens.*

```text
drop B -> LEFT_WAITLIST
  Removed from the waitlist for C-201.
```

**8.** type: `show`  
*A still holds the seat. Only C is waiting.*

```text
enrolled (1/1): [A]
waitlist (1): [C]
```

**9.** type: `enroll B`  
*B asks again and goes to the back of the queue (position 2).*

```text
enroll B -> WAITLISTED (position 2)
  Course is full. You are on the waitlist at position 2.
```

**10.** type: `show`  
*Waitlist order is now C, B.*

```text
enrolled (1/1): [A]
waitlist (2): [C, B]
```

**11.** type: `drop A`  
*A drops: the earliest waiter (C) is promoted.*

```text
drop A -> DROPPED
  Dropped from C-201. Promoted from the waitlist: C.
  promoted: [C]
```

**12.** type: `enroll A`  
*A comes back. The course is full, so A joins the back of the queue (position 2, behind B).*

```text
enroll A -> WAITLISTED (position 2)
  Course is full. You are on the waitlist at position 2.
```

**13.** type: `show`  
*Enrolled: C. Waiting: B then A.*

```text
enrolled (1/1): [C]
waitlist (2): [B, A]
```

**Check:**
- Leaving the queue freed no seat (step 7), and returning learners always go to the back.

Type `quit` to leave.

---

### Scenario 8 — An offering with no prerequisites

**Checks:** Acceptance criterion 1 (empty prerequisite rule)  
**Purpose:** With no prerequisites everyone is eligible, even a learner who has completed nothing.

Start the CLI:

```powershell
java -cp target\classes com.example.waitlist.Cli --course C-100 --capacity 1
```

It prints `course C-100: capacity 1, prerequisites []`. Now type each command below, one per line, pressing Enter after each. (In a real terminal your typed commands appear between the outputs; only the program's output is shown here.)

**1.** type: `learner A`  
*A has completed nothing.*

```text
registered A (completed: [])
```

**2.** type: `learner B`

```text
registered B (completed: [])
```

**3.** type: `enroll A`  
*No prerequisites means A is eligible: enrolled.*

```text
enroll A -> ENROLLED
  Enrolled in C-100.
```

**4.** type: `enroll B`  
*The course is full: B waits, and the message says the course is full (not a prerequisite message).*

```text
enroll B -> WAITLISTED (position 1)
  Course is full. You are on the waitlist at position 1.
```

**5.** type: `drop A`  
*B is promoted.*

```text
drop A -> DROPPED
  Dropped from C-100. Promoted from the waitlist: B.
  promoted: [B]
```

**Check:**
- The first line the CLI printed was `prerequisites []`, and nobody was asked to complete anything.

Type `quit` to leave.

---

## Part F — Startup argument errors

Bad startup arguments must stop the program with a clear message and exit code 2 (they must never start a session). Run each line and check the output. In PowerShell, check the exit code right after with `$LASTEXITCODE`.

| Command (after `java -cp target\classes com.example.waitlist.Cli`) | First line printed | Exit code |
|---|---|---|
| `--course C-201 --capacity 0` | `error: capacity must be at least 1 but was 0` | 2 |
| `--course C-201 --capacity abc` | `error: --capacity must be a whole number but was 'abc'` | 2 |
| `--capacity 2` | `error: --course is required` | 2 |
| `--course C-201` | `error: --capacity is required` | 2 |
| `--course C-201 --capacity 2 --prereq C-201` | `error: a course cannot be its own prerequisite: C-201` | 2 |
| `--course C-201 --capacity 2 --bogus` | `error: unknown option '--bogus'` | 2 |

**Tick:** each prints one `error:` line (followed by the usage text) and exits with 2.

---

## Part G — Prove the tests can fail (optional)

Passing tests only mean something if they would fail when the code is wrong. Two ways to see that.

### G1. Break the code yourself (about 2 minutes)

This removes the capacity check, then restores it.

```powershell
Copy-Item src\main\java\com\example\waitlist\CourseOfferingService.java $env:TEMP\CourseOfferingService.java.bak
```

Open `src\main\java\com\example\waitlist\CourseOfferingService.java`, find the method `hasFreeSeat`, and change
`return enrolled.size() < offering.capacity();` to `return true;`. Save, then:

```powershell
mvn test
```

Expected: **BUILD FAILURE** with dozens of failing tests (about 40), many with messages like `I1 violated`. Now restore the file:

```powershell
Copy-Item $env:TEMP\CourseOfferingService.java.bak src\main\java\com\example\waitlist\CourseOfferingService.java -Force
mvn test
```

Expected: `Tests run: 276, Failures: 0` and `BUILD SUCCESS` again. **Do not skip the restore step.**

### G2. Run the full mutation check (about 6 minutes)

```powershell
python -I scripts\mutation_check.py
```

It breaks the code in 23 different ways, one at a time, runs the tests each time, and restores the code afterwards. Expected last lines: `23 of 23 mutations caught.` Do not edit the source files while it runs.

---

## Part H — Acceptance criteria checklist

| # | Criterion (from the brief) | How to see it | Done |
|---|---|---|---|
| 1 | Enrollment succeeds when capacity remains and the learner is eligible | Scenario 1 (steps 4, 6), Scenario 3 (step 6), Scenario 8 | [ ] |
| 2 | When full, an eligible learner joins the waitlist once; duplicates create no duplicate records | Scenario 1 (steps 5, 8, 9, 10) | [ ] |
| 3 | Dropping opens a seat and promotes the earliest eligible waiter | Scenario 2 (all), Scenario 4 (step 14) | [ ] |
| 4 | Ineligible learners are never enrolled or promoted; skip/retain policy applied consistently | Scenarios 3, 4, 5 | [ ] |
| 5 | Invalid requests and duplicate drops return clear results without corrupting state | Scenario 6 (compare step 7 with step 17) | [ ] |
| 6 | Tests cover capacity, full, duplicates, FIFO, prerequisite failure, invalid/repeated drops, and concurrency | Part B (`mvn test`), especially `ConcurrencyTest` | [ ] |
| 7 | AI use recorded, with verification | `docs/AI_USAGE_RECORD.md`; Part G | [ ] |

---

## Part I — Troubleshooting

| Problem | Cause and fix |
|---|---|
| `mvn` is not recognised | Maven is not on your PATH. Open a new terminal, or use the full path to `mvn.cmd`. |
| `release version 21 not supported` / compile errors about Java version | Your `java` is older than 21. Install JDK 21 and check `java -version`. |
| Maven cannot download dependencies | The first run needs internet. Check your network or proxy settings. |
| PowerShell says `The '<' operator is reserved` | PowerShell has no `<` redirection. Use `Get-Content file \| java ...` or `cmd /c "java ... < file"` as shown above. |
| `Could not find or load main class` | Run `mvn -q -DskipTests compile` first, from the project folder, and keep `target\classes` in the command. |
| The first command of a piped script seems ignored | Fixed in this version (a PowerShell byte-order mark is now stripped). If you see it, you are running an old build: re-run `mvn -q -DskipTests compile`. |
| `fc` reports differences | Open `actual.txt` next to the `.expected.txt` file. Line endings do not matter to the automated test, but `fc` is strict; try Git Bash's `diff` instead. |
| `The paging file is too small` / `insufficient memory for the Java Runtime Environment` | Your computer is out of memory, not a problem with the project. Close other programs and retry. Low-memory fallback: `set MAVEN_OPTS=-Xms16m -Xmx192m -XX:+UseSerialGC` then `mvn test -DargLine="-Xms16m -Xmx192m -XX:+UseSerialGC"`. A failed run may leave an `hs_err_pid*.log` file in the folder; delete it. |
| A concurrency test fails once and then passes | Tell someone: the tests are designed to pass every time. Re-run `mvn test` a few times and note the test name and message. |

---

## Part J — Your results sheet

Fill this in as you go.

| Step | Result (pass / fail) | Notes |
|---|---|---|
| A — tools (Java 21, Maven) | | |
| B — `mvn test`: 276 tests, 0 failures | | |
| C — behaviour check, no differences | | |
| D — worked example matches | | |
| E1 — seats, full, duplicates | | |
| E2 — FIFO promotion | | |
| E3 — prerequisite failure | | |
| E4 — skip over, keep place | | |
| E5 — no overtaking | | |
| E6 — invalid and repeated requests | | |
| E7 — leave queue, re-enroll | | |
| E8 — no prerequisites | | |
| F — startup errors, exit code 2 | | |
| G1 — break and restore (optional) | | |
| G2 — mutation check 23/23 (optional) | | |

Date run: ____________    Machine / Java version: ____________________
