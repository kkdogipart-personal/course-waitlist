package com.example.waitlist;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Acceptance criteria 3 and 5 (drop side): FIFO promotion, invalid and repeated drops. */
class DropTest {

    // ------------------------------------------------------------------ AC3: drop opens a seat, FIFO promotion

    @Test
    void droppingWithNobodyWaitingJustOpensTheSeat() {
        Fixture f = new Fixture(1).eligible("A", "B");
        f.enroll("A");

        RegistrationResult result = f.drop("A");

        assertEquals(Status.DROPPED, result.status());
        assertEquals("Dropped from C-201. The seat is open.", result.message());
        assertEquals(List.of(), result.promoted());
        assertEquals(List.of(), f.enrolled());
        assertEquals(Status.ENROLLED, f.enroll("B").status(), "the freed seat can be taken");
    }

    @Test
    void dropPromotesTheEarliestWaiter() {
        Fixture f = new Fixture(1).eligible("A", "B", "C");
        f.enrollAll("A", "B", "C");

        RegistrationResult result = f.drop("A");

        assertEquals(Status.DROPPED, result.status());
        assertEquals("Dropped from C-201. Promoted from the waitlist: B.", result.message());
        assertEquals(List.of("B"), result.promoted());
        assertEquals(List.of("B"), f.enrolled());
        assertEquals(List.of("C"), f.waitlist());
    }

    @Test
    void fifoOrderHoldsAcrossManyDrops() {
        Fixture f = new Fixture(2).eligible("A", "B", "C", "D", "E", "F");
        f.enrollAll("A", "B", "C", "D", "E", "F");
        assertEquals(List.of("A", "B"), f.enrolled());
        assertEquals(List.of("C", "D", "E", "F"), f.waitlist());

        assertEquals(List.of("C"), f.drop("A").promoted());
        assertEquals(List.of("D"), f.drop("B").promoted());
        assertEquals(List.of("E"), f.drop("C").promoted());
        assertEquals(List.of("F"), f.drop("D").promoted());

        assertEquals(List.of("E", "F"), f.enrolled());
        assertEquals(List.of(), f.waitlist());
    }

    @Test
    void dropOutOfOrderStillPromotesInQueueOrder() {
        Fixture f = new Fixture(3).eligible("A", "B", "C", "D", "E");
        f.enrollAll("A", "B", "C", "D", "E");

        f.drop("C"); // the last enrolled learner drops first

        assertEquals(List.of("A", "B", "D"), f.enrolled());
        assertEquals(List.of("E"), f.waitlist());
    }

    @Test
    void eachFreedSeatPromotesExactlyOneLearner() {
        Fixture f = new Fixture(3).eligible("A", "B", "C", "D", "E", "F");
        f.enrollAll("A", "B", "C", "D", "E", "F");

        RegistrationResult result = f.drop("B");

        assertEquals(1, result.promoted().size());
        assertEquals(3, f.enrolled().size());
        assertEquals(List.of("E", "F"), f.waitlist());
    }

    // ------------------------------------------------------------------ AC5: repeated and invalid drops

    @Test
    void repeatedDropReturnsNotRegisteredAndPromotesNobody() {
        Fixture f = new Fixture(1).eligible("A", "B", "C");
        f.enrollAll("A", "B", "C");
        f.drop("A"); // B promoted
        OfferingSnapshot afterFirstDrop = f.service.snapshot();

        for (int i = 0; i < 10; i++) {
            RegistrationResult again = f.drop("A");
            assertEquals(Status.NOT_REGISTERED, again.status());
            assertEquals(List.of(), again.promoted());
            assertEquals(afterFirstDrop, f.service.snapshot(), "a repeated drop must not change anything");
        }
        assertEquals(List.of("B"), f.enrolled());
        assertEquals(List.of("C"), f.waitlist());
    }

    @Test
    void dropOfNeverRegisteredLearnerChangesNothing() {
        Fixture f = new Fixture(1).eligible("A", "B", "Z");
        f.enrollAll("A", "B");
        OfferingSnapshot before = f.service.snapshot();

        RegistrationResult result = f.drop("Z"); // known to the directory, never registered here

        assertEquals(Status.NOT_REGISTERED, result.status());
        assertEquals("Learner Z is neither enrolled nor waitlisted for C-201; nothing changed.", result.message());
        assertEquals(before, f.service.snapshot());
    }

    @Test
    void dropOfUnknownLearnerIsNotRegisteredAndChangesNothing() {
        Fixture f = new Fixture(1).eligible("A", "B");
        f.enrollAll("A", "B");
        OfferingSnapshot before = f.service.snapshot();

        RegistrationResult result = f.drop("ghost");

        assertEquals(Status.NOT_REGISTERED, result.status());
        assertEquals(before, f.service.snapshot());
    }

    @Test
    void nullAndBlankDropIdsAreInvalidAndChangeNothing() {
        Fixture f = new Fixture(1).eligible("A", "B");
        f.enrollAll("A", "B");
        OfferingSnapshot before = f.service.snapshot();

        for (String bad : new String[] {null, "", "  ", "\t"}) {
            RegistrationResult result = f.drop(bad);
            assertEquals(Status.INVALID_REQUEST, result.status());
            assertEquals("Learner ID must not be blank; the request was ignored.", result.message());
        }

        assertEquals(before, f.service.snapshot());
    }

    @Test
    void dropIdsAreTrimmed() {
        Fixture f = new Fixture(1).eligible("A", "B");
        f.enrollAll("A", "B");

        RegistrationResult result = f.drop("  A ");

        assertEquals(Status.DROPPED, result.status());
        assertEquals("A", result.learnerId());
        assertEquals(List.of("B"), f.enrolled());
    }

    @Test
    void dropIsCaseSensitive() {
        Fixture f = new Fixture(1).eligible("A");
        f.enroll("A");

        assertEquals(Status.NOT_REGISTERED, f.drop("a").status());
        assertEquals(List.of("A"), f.enrolled());
    }

    // ------------------------------------------------------------------ leaving the waitlist

    @Test
    void waitlistedLearnerCanLeaveTheQueue() {
        Fixture f = new Fixture(1).eligible("A", "B", "C", "D");
        f.enrollAll("A", "B", "C", "D");

        RegistrationResult result = f.drop("C");

        assertEquals(Status.LEFT_WAITLIST, result.status());
        assertEquals("Removed from the waitlist for C-201.", result.message());
        assertEquals(List.of(), result.promoted());
        assertEquals(List.of("A"), f.enrolled(), "leaving the queue frees no seat");
        assertEquals(List.of("B", "D"), f.waitlist());
        assertEquals(2, f.status("D").waitlistPosition(), "learners behind move up");
    }

    @Test
    void leavingTheQueueTwiceIsNotRegisteredTheSecondTime() {
        Fixture f = new Fixture(1).eligible("A", "B");
        f.enrollAll("A", "B");
        f.drop("B");

        assertEquals(Status.NOT_REGISTERED, f.drop("B").status());
        assertEquals(List.of("A"), f.enrolled());
        assertEquals(List.of(), f.waitlist());
    }

    @Test
    void ineligibleWaiterCanLeaveTheQueueToo() {
        Fixture f = new Fixture(1).eligible("A").ineligible("D");
        f.enrollAll("A", "D");

        assertEquals(Status.LEFT_WAITLIST, f.drop("D").status());
        assertEquals(List.of(), f.waitlist());
    }

    // ------------------------------------------------------------------ re-enrolling after a drop (assumption W9)

    @Test
    void learnerWhoDroppedCanEnrollAgainWhenASeatIsFree() {
        Fixture f = new Fixture(2).eligible("A");
        f.enroll("A");
        f.drop("A");

        RegistrationResult result = f.enroll("A");

        assertEquals(Status.ENROLLED, result.status());
        assertEquals(List.of("A"), f.enrolled());
    }

    @Test
    void learnerWhoDroppedJoinsTheBackOfTheQueueWhenFull() {
        Fixture f = new Fixture(1).eligible("A", "B", "C");
        f.enrollAll("A", "B", "C");
        f.drop("A"); // B promoted; C still waiting

        RegistrationResult result = f.enroll("A");

        assertEquals(Status.WAITLISTED, result.status());
        assertEquals(2, result.waitlistPosition());
        assertEquals(List.of("C", "A"), f.waitlist());
    }

    @Test
    void learnerWhoLeftTheQueueJoinsTheBackWhenTheyReturn() {
        Fixture f = new Fixture(1).eligible("A", "B", "C");
        f.enrollAll("A", "B", "C");
        f.drop("B");

        f.enroll("B");

        assertEquals(List.of("C", "B"), f.waitlist());
    }
}
