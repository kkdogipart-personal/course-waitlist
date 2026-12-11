package com.example.waitlist;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Acceptance criteria 1 and 4: an ineligible learner waits but is never enrolled or promoted; the
 * earliest <em>eligible</em> waiter is promoted; ineligible waiters are skipped over and keep their
 * position (docs/DESIGN.md §4).
 */
class WaitlistPolicyTest {

    private static final String HEAD_INELIGIBLE_MESSAGE =
            "You are first in the waitlist, but you can be enrolled only once you complete: C-101."
                    + " Until then, eligible learners behind you are offered open seats first.";

    private static List<String> ids(List<SkippedLearner> skipped) {
        return skipped.stream().map(SkippedLearner::learnerId).toList();
    }

    // ------------------------------------------------------------------ ineligible learners wait

    @Test
    void ineligibleLearnerIsWaitlistedNotEnrolledEvenWhenSeatsAreFree() {
        Fixture f = new Fixture(2).ineligible("D");

        RegistrationResult result = f.enroll("D");

        assertEquals(Status.WAITLISTED, result.status());
        assertEquals(1, result.waitlistPosition());
        assertEquals(List.of("C-101"), result.missingPrerequisites());
        assertEquals(HEAD_INELIGIBLE_MESSAGE, result.message());
        assertEquals(List.of(), f.enrolled());
        assertEquals(List.of("D"), f.waitlist());
        assertEquals(2, f.service.snapshot().availableSeats());
    }

    @Test
    void ineligibleLearnerOnFullCourseJoinsWaitlist() {
        Fixture f = new Fixture(1).eligible("A").ineligible("D");
        f.enroll("A");

        RegistrationResult result = f.enroll("D");

        assertEquals(Status.WAITLISTED, result.status());
        assertEquals(List.of("A"), f.enrolled());
        assertEquals(List.of("D"), f.waitlist());
    }

    @Test
    void ineligibleLearnerBehindTheHeadGetsThePlainWaitMessage() {
        Fixture f = new Fixture(1).eligible("A").ineligible("D1", "D2");
        f.enrollAll("A", "D1");

        RegistrationResult result = f.enroll("D2");

        assertEquals(2, result.waitlistPosition());
        assertEquals("You are on the waitlist at position 2 but cannot be promoted until you complete: C-101.",
                result.message());
    }

    @Test
    void messageListsEveryMissingPrerequisiteSorted() {
        Fixture f = new Fixture(Offering.of("C-201", 2, "C-103", "C-101", "C-102"));
        f.directory.register("D", "C-102");

        RegistrationResult result = f.enroll("D");

        assertEquals(List.of("C-101", "C-103"), result.missingPrerequisites());
        assertEquals("You are first in the waitlist, but you can be enrolled only once you complete:"
                + " C-101, C-103. Until then, eligible learners behind you are offered open seats first.",
                result.message());
    }

    @Test
    void positionCountsIneligibleEntries() {
        Fixture f = new Fixture(1).eligible("A", "E").ineligible("D");
        f.enroll("A");
        f.enroll("D");

        RegistrationResult result = f.enroll("E");

        assertEquals(2, result.waitlistPosition());
        assertEquals(List.of("D", "E"), f.waitlist());
    }

    // ------------------------------------------------------------------ skip over, retain position

    @Test
    void eligibleNewcomerTakesFreeSeatAheadOfIneligibleWaiter() {
        // design §4 worked example, steps 1-3
        Fixture f = new Fixture(2).eligible("A", "B").ineligible("D");
        f.enroll("A");
        f.enroll("D");

        RegistrationResult result = f.enroll("B");

        assertEquals(Status.ENROLLED, result.status());
        assertEquals(List.of("A", "B"), f.enrolled());
        assertEquals(List.of("D"), f.waitlist());
        assertEquals(List.of("D"), ids(result.skipped()));
    }

    @Test
    void ineligibleHeadIsSkippedAndRetainedInPosition() {
        Fixture f = new Fixture(1).eligible("A", "E", "G").ineligible("D");
        f.enrollAll("A", "D", "E", "G");
        assertEquals(List.of("D", "E", "G"), f.waitlist());

        RegistrationResult result = f.drop("A");

        assertEquals(Status.DROPPED, result.status());
        assertEquals(List.of("E"), result.promoted());
        assertEquals(List.of("E"), f.enrolled());
        assertEquals(List.of("D", "G"), f.waitlist());
        assertEquals(List.of("D"), ids(result.skipped()));
        assertEquals(List.of("C-101"), result.skipped().get(0).missingPrerequisites());
        assertEquals(1, f.status("D").waitlistPosition());
    }

    @Test
    void skippedLearnerIsPromotedAheadOfLaterWaitersOnceEligible() {
        // design §4 worked example, steps 4-6
        Fixture f = new Fixture(1).eligible("A", "E", "F").ineligible("D");
        f.enrollAll("A", "D", "E");
        f.drop("A");
        assertEquals(List.of("E"), f.enrolled());
        assertEquals(List.of("D"), f.waitlist());
        f.enroll("F");
        assertEquals(List.of("D", "F"), f.waitlist());

        f.complete("D");
        RegistrationResult result = f.drop("E");

        assertEquals(List.of("D"), result.promoted());
        assertEquals(List.of("D"), f.enrolled());
        assertEquals(List.of("F"), f.waitlist());
    }

    @Test
    void skippedListStopsWhenSeatsRunOut() {
        Fixture f = new Fixture(1).eligible("A", "E").ineligible("D", "G");
        f.enrollAll("A", "D", "E", "G");

        RegistrationResult result = f.drop("A");

        assertEquals(List.of("E"), result.promoted());
        assertEquals(List.of("D"), ids(result.skipped())); // G was never examined
        assertEquals(List.of("D", "G"), f.waitlist());
    }

    @Test
    void whenEveryWaiterIsIneligibleTheSeatStaysOpenAndEveryoneKeepsPlace() {
        Fixture f = new Fixture(1).eligible("A").ineligible("D", "G");
        f.enrollAll("A", "D", "G");

        RegistrationResult result = f.drop("A");

        assertEquals(Status.DROPPED, result.status());
        assertEquals(List.of(), result.promoted());
        assertEquals(List.of("D", "G"), ids(result.skipped()));
        assertEquals("Dropped from C-201. No eligible learner was waiting; ineligible learners keep their place.",
                result.message());
        assertEquals(List.of(), f.enrolled());
        assertEquals(List.of("D", "G"), f.waitlist());
    }

    @Test
    void eligibleNewcomerTakesTheOpenSeatWhileIneligibleWaitersKeepWaiting() {
        Fixture f = new Fixture(1).eligible("A", "H").ineligible("D", "G");
        f.enrollAll("A", "D", "G");
        f.drop("A");

        RegistrationResult result = f.enroll("H");

        assertEquals(Status.ENROLLED, result.status());
        assertEquals(List.of("H"), f.enrolled());
        assertEquals(List.of("D", "G"), f.waitlist());
    }

    @Test
    void skippedResultCarriesTheMessageForTheLearner() {
        Fixture f = new Fixture(1).eligible("A", "E").ineligible("D");
        f.enrollAll("A", "D", "E");

        SkippedLearner skipped = f.drop("A").skipped().get(0);

        assertEquals("D", skipped.learnerId());
        assertEquals("A seat was available and you were considered for it, but you are not eligible."
                + " Your place in the waitlist is kept. Complete: C-101 to be considered for the next opening.",
                skipped.message());
    }

    // ------------------------------------------------------------------ fill before enroll (I5)

    @Test
    void newcomerCannotOvertakeAWaiterWhoHasBecomeEligible() {
        Fixture f = new Fixture(1).eligible("A", "F").ineligible("D");
        f.enrollAll("A", "D");
        f.drop("A"); // seat open, D skipped
        f.complete("D"); // D is now eligible, but nothing has promoted them yet

        RegistrationResult result = f.enroll("F");

        assertEquals(List.of("D"), result.promoted());
        assertEquals(Status.WAITLISTED, result.status());
        assertEquals(1, result.waitlistPosition());
        assertEquals(List.of("D"), f.enrolled());
        assertEquals(List.of("F"), f.waitlist());
    }

    @Test
    void repeatRequestFromAWaiterWhoBecameEligibleEnrollsThem() {
        Fixture f = new Fixture(1).eligible("A").ineligible("D");
        f.enrollAll("A", "D");
        f.drop("A");
        f.complete("D");

        RegistrationResult result = f.enroll("D");

        assertEquals(Status.ENROLLED, result.status());
        assertEquals("Enrolled in C-201 from the waitlist.", result.message());
        assertEquals(List.of("D"), result.promoted());
        assertEquals(List.of("D"), f.enrolled());
        assertEquals(List.of(), f.waitlist());
    }

    @Test
    void repeatRequestFromAStillIneligibleWaiterStaysWaitingAndIsReportedSkipped() {
        Fixture f = new Fixture(2).ineligible("D");
        f.enroll("D");

        RegistrationResult result = f.enroll("D");

        assertEquals(Status.ALREADY_WAITLISTED, result.status());
        assertEquals(1, result.waitlistPosition());
        assertEquals(HEAD_INELIGIBLE_MESSAGE, result.message());
        assertEquals(List.of("D"), ids(result.skipped()));
        assertEquals(List.of("D"), f.waitlist());
        assertEquals(List.of(), f.enrolled());
    }

    // ------------------------------------------------------------------ processWaitlist

    @Test
    void processWaitlistPromotesALearnerWhoBecameEligible() {
        Fixture f = new Fixture(1).eligible("A").ineligible("D");
        f.enrollAll("A", "D");
        f.drop("A");
        f.complete("D");

        PromotionReport report = f.process();

        assertEquals(List.of("D"), report.promoted());
        assertEquals(List.of(), report.skipped());
        assertEquals(List.of("D"), f.enrolled());
        assertEquals(List.of(), f.waitlist());
    }

    @Test
    void processWaitlistDoesNothingWhenNobodyIsEligible() {
        Fixture f = new Fixture(1).eligible("A").ineligible("D");
        f.enrollAll("A", "D");
        f.drop("A");

        PromotionReport report = f.process();

        assertEquals(List.of(), report.promoted());
        assertEquals(List.of("D"), ids(report.skipped()));
        assertEquals(List.of("D"), f.waitlist());
    }

    @Test
    void processWaitlistDoesNothingWhenFull() {
        Fixture f = new Fixture(1).eligible("A", "B");
        f.enrollAll("A", "B");

        PromotionReport report = f.process();

        assertEquals(List.of(), report.promoted());
        assertEquals(List.of(), report.skipped());
        assertEquals(List.of("A"), f.enrolled());
        assertEquals(List.of("B"), f.waitlist());
    }

    @Test
    void processWaitlistWithAnEmptyQueueDoesNothing() {
        Fixture f = new Fixture(2).eligible("A");
        f.enroll("A");

        PromotionReport report = f.process();

        assertEquals(List.of(), report.promoted());
        assertEquals(List.of("A"), f.enrolled());
    }

    @Test
    void severalFreeSeatsAreFilledInQueueOrder() {
        Fixture f = new Fixture(2).eligible("A", "B").ineligible("D", "E");
        f.enrollAll("A", "B", "D", "E");
        f.drop("A");
        f.drop("B"); // two seats open, nobody eligible
        assertEquals(List.of(), f.enrolled());
        f.complete("E");
        f.complete("D");

        PromotionReport report = f.process();

        assertEquals(List.of("D", "E"), report.promoted()); // queue order, not completion order
        assertEquals(List.of("D", "E"), f.enrolled());
        assertEquals(List.of(), f.waitlist());
    }

    @Test
    void processWaitlistSkipsIneligibleAndFillsFromLaterEligibleWaiters() {
        Fixture f = new Fixture(2).eligible("A", "B").ineligible("D", "E", "G");
        f.enrollAll("A", "B", "D", "E", "G");
        f.drop("A");
        f.drop("B");
        f.complete("E");
        f.complete("G");

        PromotionReport report = f.process();

        assertEquals(List.of("E", "G"), report.promoted());
        assertEquals(List.of("D"), ids(report.skipped()));
        assertEquals(List.of("D"), f.waitlist());
    }

    // ------------------------------------------------------------------ one policy, every trigger

    enum Trigger {
        PROCESS_WAITLIST, NEWCOMER_ENROLLS, WAITER_REENROLLS
    }

    @ParameterizedTest
    @EnumSource(Trigger.class)
    void samePolicyAppliesWhateverTriggersThePromotionPass(Trigger trigger) {
        Fixture f = new Fixture(1).eligible("A", "G").ineligible("D", "E");
        f.enrollAll("A", "D", "E");
        f.drop("A"); // seat open; D and E both ineligible
        f.complete("E"); // E becomes eligible; D stays ineligible and is ahead of E

        switch (trigger) {
            case PROCESS_WAITLIST -> f.process();
            case NEWCOMER_ENROLLS -> f.enroll("G");
            case WAITER_REENROLLS -> f.enroll("E");
        }

        assertEquals(List.of("E"), f.enrolled(), "E, the earliest eligible waiter, is promoted");
        assertEquals("D", f.waitlist().get(0), "ineligible D is skipped but keeps the front position");
    }

    // ------------------------------------------------------------------ eligibility is current, not a join-time snapshot

    @Test
    void eligibilityIsReevaluatedAtPromotionNotSnapshottedAtJoin() {
        Map<String, Set<String>> records = new ConcurrentHashMap<>();
        for (String id : List.of("A", "X", "Y")) {
            records.put(id, Set.of("C-101"));
        }
        CourseOfferingService service = new CourseOfferingService(
                Offering.of("C-201", 1, "C-101"), id -> Optional.ofNullable(records.get(id)));
        service.enroll("A");
        service.enroll("X"); // eligible at join time
        service.enroll("Y");
        records.put("X", Set.of()); // X's record changes while waiting: no longer eligible

        RegistrationResult result = service.drop("A");

        assertEquals(List.of("Y"), result.promoted(), "Y is promoted because X is no longer eligible");
        assertEquals(List.of("X"), ids(result.skipped()));
        assertEquals(List.of("X"), service.snapshot().waitlist(), "X keeps their place");
        assertEquals(1, service.status("X").waitlistPosition());
    }

    @Test
    void waiterWhoseRecordCannotBeFoundIsNeverPromotedEvenWithoutPrerequisites() {
        Map<String, Set<String>> records = new ConcurrentHashMap<>();
        for (String id : List.of("A", "X", "Y")) {
            records.put(id, Set.of());
        }
        CourseOfferingService service = new CourseOfferingService(
                Offering.of("C-201", 1), id -> Optional.ofNullable(records.get(id))); // no prerequisites
        service.enroll("A");
        service.enroll("X");
        service.enroll("Y");
        records.remove("X"); // X's record vanishes from the directory

        RegistrationResult result = service.drop("A");

        assertEquals(List.of("Y"), result.promoted());
        assertEquals(List.of("X"), ids(result.skipped()));
        assertEquals("A seat was available and you were considered for it, but your learner record could not"
                + " be verified. Your place in the waitlist is kept.", result.skipped().get(0).message());
        assertEquals(List.of("X"), service.snapshot().waitlist());
        assertEquals("Your learner record could not be verified, so you cannot be promoted until it is.",
                service.status("X").message());
    }

    // ------------------------------------------------------------------ status (read-only)

    @Test
    void statusOfEnrolledLearner() {
        Fixture f = new Fixture(1).eligible("A");
        f.enroll("A");

        RegistrationResult result = f.status("A");

        assertEquals(Status.ENROLLED, result.status());
        assertEquals("Enrolled in C-201.", result.message());
    }

    @Test
    void statusOfEligibleWaiterOnFullCourse() {
        Fixture f = new Fixture(1).eligible("A", "B");
        f.enrollAll("A", "B");

        RegistrationResult result = f.status("B");

        assertEquals(Status.WAITLISTED, result.status());
        assertEquals(1, result.waitlistPosition());
        assertEquals("Course is full. You are on the waitlist at position 1.", result.message());
    }

    @Test
    void statusOfIneligibleHeadLearnerSaysNextOnlyIfEligible() {
        Fixture f = new Fixture(1).eligible("A").ineligible("D");
        f.enrollAll("A", "D");

        RegistrationResult result = f.status("D");

        assertEquals(Status.WAITLISTED, result.status());
        assertEquals(1, result.waitlistPosition());
        assertEquals(List.of("C-101"), result.missingPrerequisites());
        assertEquals(HEAD_INELIGIBLE_MESSAGE, result.message());
    }

    @Test
    void headMessageAppliesToWhoeverReachesTheFrontOfTheQueue() {
        Fixture f = new Fixture(1).eligible("A").ineligible("D1", "D2");
        f.enrollAll("A", "D1", "D2");
        assertEquals(2, f.status("D2").waitlistPosition());

        f.drop("D1"); // the learner ahead leaves

        RegistrationResult result = f.status("D2");
        assertEquals(1, result.waitlistPosition());
        assertEquals(HEAD_INELIGIBLE_MESSAGE, result.message());
    }

    @Test
    void statusReflectsEligibilityGainedWhileWaitingOnAFullCourse() {
        Fixture f = new Fixture(1).eligible("A").ineligible("D");
        f.enrollAll("A", "D");
        f.complete("D");

        RegistrationResult result = f.status("D");

        assertEquals(List.of(), result.missingPrerequisites());
        assertEquals("Course is full. You are on the waitlist at position 1.", result.message());
    }

    @Test
    void statusNeverPromotesAnyone() {
        Fixture f = new Fixture(1).eligible("A").ineligible("D");
        f.enrollAll("A", "D");
        f.drop("A");
        f.complete("D"); // seat is free and D is eligible, but nothing has run the pass yet
        OfferingSnapshot before = f.service.snapshot();

        RegistrationResult result = f.status("D");

        assertEquals("A seat is available and you are eligible. You are at position 1 and will be enrolled"
                + " when the waitlist is next processed.", result.message());
        assertEquals(before, f.service.snapshot(), "status is read-only");
    }

    @Test
    void statusOfUnregisteredAndInvalidRequests() {
        Fixture f = new Fixture(1).eligible("A");

        assertEquals(Status.NOT_REGISTERED, f.status("A").status());
        assertEquals(Status.NOT_REGISTERED, f.status("ghost").status());
        assertEquals(Status.INVALID_REQUEST, f.status(" ").status());
        assertEquals(Status.INVALID_REQUEST, f.status(null).status());
        assertTrue(f.enrolled().isEmpty());
    }
}
