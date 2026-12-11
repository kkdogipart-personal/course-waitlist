# Limitations and Follow-up Risks

Found within the scope of this slice (one offering; enroll, drop, FIFO waitlist promotion). Each item says what it means and what a next step would be. None of these is a known capacity, uniqueness or FIFO defect; those are covered by the tests and the mutation check.

## Behaviour a user could find surprising

1. **Waitlist position counts ineligible entries (design W3).** An eligible learner behind an ineligible one is told "position 2" even though the ineligible learner will be skipped, so their *effective* turn is earlier. The message does not say this. *Next step:* report an "effective position" or "N ahead of you are ineligible".
2. **Early queueing keeps priority (trade-off T1).** A not-yet-eligible learner who joined early outranks later eligible arrivals once they qualify. This follows from "skip over, retain position"; it is a policy choice, not a bug, but it should be confirmed with the product owner.
3. **A repeat `enroll` from a waitlisted learner can promote *other* people** (R5 exception). It never changes the requester's own record; the tests pin this behaviour.
4. **IDs are trimmed with `String.strip()`**, which does not remove a non-breaking space; `"A "` is treated as a different ID. Case-sensitive matching is deliberate (R1).

## Correctness and robustness boundaries

5. **Eligibility changes are not event-driven.** If a learner completes a prerequisite while a seat is free, nothing happens until the next `enroll`/`drop` or an explicit `processWaitlist()`. *Next step:* have whatever updates learner records call `processWaitlist()`.
6. **Failing directory fails closed, silently.** If the learner directory throws while the promotion pass runs, affected waiters are skipped (never promoted on unreadable data) and the triggering `drop` still succeeds. But nothing is logged, so an operator would not notice; I5 may be temporarily false until `processWaitlist()` is re-run. A failing lookup for a brand-new learner makes `enroll` throw, before any change. *Next step:* structured logging/metrics on directory failures.
7. **The directory is called while the lock is held.** Acceptable for an in-memory directory; a remote one would add latency inside the critical section and would need eligibility fetched outside the lock and re-validated.
8. **A learner enrolled earlier stays enrolled if their records later change (P6).** There is no revocation or re-validation of enrolled learners.
9. **Per-request O(n) work.** Position lookup and the promotion pass scan the waitlist. Fine for one course offering; ineligible entries are never expired, so a very long queue of ineligible learners makes each enroll/drop slower.

## Data and exposure

10. **Results include other learners' IDs.** `promoted` and `skipped` in a result (and the "skipped" message) name third parties, even in the response to a newcomer's `enroll`. This is intentional: the service has no notification channel, so it returns who needs telling. It assumes a trusted in-process caller. *Next step:* if exposed over an API, return third-party detail only to an internal notifier, not to the requesting learner.
11. **The waitlist is unbounded** (W7) and there is **no persistence**: a restart loses every enrollment and queue entry. A real store needs enroll/drop/promote in one transaction with a row lock on the offering.

## Scope not covered (by the brief, not oversights)

12. Single offering only; single-process lock, not distributed; AND-only prerequisites (no OR-groups, grades, co-requisites, exemptions); no authentication, notification delivery, waitlist expiry or offer-acceptance window; "FIFO under concurrency" means lock-acquisition order, not client-observed arrival time.

## Interpretation risk

13. **Ineligible learners may wait (DESIGN §2.1).** This is the candidate's documented reading of acceptance criteria 2 and 4. A reviewer who reads "eligible" in criterion 2 as a strict entry gate would expect ineligible learners to be rejected instead. The alternative is a small change: reject with a `PREREQUISITE_NOT_MET` status in `enrollNewLearner` instead of waitlisting.
