package com.example.waitlist;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Checks the design invariants (docs/DESIGN.md §9) against a snapshot. Run after every operation in
 * the tests so a state-corrupting bug cannot hide behind a passing assertion.
 *
 * <p>I3 (queue order) is asserted per test by comparing the waitlist with an expected sequence.
 */
final class Invariants {

    private Invariants() {
    }

    /**
     * I1, I2, I4 and I5. I4 is checked as "every enrolled learner is eligible now", which is valid
     * for tests whose directory only ever gains completions.
     */
    static void assertAll(CourseOfferingService service, LearnerDirectory directory) {
        assertStructural(service, directory);
        assertNoFreeSeatWithEligibleWaiter(service, directory);
    }

    static void assertStructural(CourseOfferingService service, LearnerDirectory directory) {
        OfferingSnapshot snapshot = service.snapshot();
        Offering offering = service.offering();
        List<String> enrolled = snapshot.enrolled();
        List<String> waitlist = snapshot.waitlist();

        // I1: capacity is never exceeded.
        assertTrue(enrolled.size() <= offering.capacity(),
                "I1 violated: " + enrolled.size() + " enrolled for capacity " + offering.capacity());

        // I2: no duplicates in either collection, and nobody in both.
        Set<String> enrolledSet = new HashSet<>(enrolled);
        Set<String> waitlistSet = new HashSet<>(waitlist);
        assertEquals(enrolled.size(), enrolledSet.size(), "I2 violated: duplicate in enrolled " + enrolled);
        assertEquals(waitlist.size(), waitlistSet.size(), "I2 violated: duplicate in waitlist " + waitlist);
        Set<String> both = new HashSet<>(enrolledSet);
        both.retainAll(waitlistSet);
        assertTrue(both.isEmpty(), "I2 violated: in both enrolled and waitlist: " + both);

        // I4: nobody ineligible holds a seat.
        for (String learner : enrolled) {
            assertTrue(isEligible(offering, directory, learner), "I4 violated: ineligible learner enrolled: " + learner);
        }
    }

    /** I5: a free seat never coexists with an eligible waiter. */
    static void assertNoFreeSeatWithEligibleWaiter(CourseOfferingService service, LearnerDirectory directory) {
        OfferingSnapshot snapshot = service.snapshot();
        if (snapshot.availableSeats() > 0) {
            for (String waiter : snapshot.waitlist()) {
                assertFalse(isEligible(service.offering(), directory, waiter),
                        "I5 violated: seat free while eligible waiter " + waiter + " waits: " + snapshot);
            }
        }
    }

    static boolean isEligible(Offering offering, LearnerDirectory directory, String learner) {
        return directory.completedCourses(learner)
                .map(completed -> offering.missingPrerequisites(completed).isEmpty())
                .orElse(false);
    }
}
