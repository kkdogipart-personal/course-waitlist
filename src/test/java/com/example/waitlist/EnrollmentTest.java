package com.example.waitlist;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Acceptance criteria 1, 2 and 5 (enroll side): capacity, full course, duplicates, invalid requests. */
class EnrollmentTest {

    // ------------------------------------------------------------------ AC1: capacity remains

    @Test
    void enrollsEligibleLearnerWhenSeatAvailable() {
        Fixture f = new Fixture(2).eligible("A");

        RegistrationResult result = f.enroll("A");

        assertEquals(Status.ENROLLED, result.status());
        assertEquals("A", result.learnerId());
        assertEquals("Enrolled in C-201.", result.message());
        assertEquals(0, result.waitlistPosition());
        assertEquals(List.of("A"), f.enrolled());
        assertEquals(List.of(), f.waitlist());
    }

    @Test
    void enrollsUpToCapacityInRequestOrder() {
        Fixture f = new Fixture(3).eligible("A", "B", "C");

        assertEquals(Status.ENROLLED, f.enroll("A").status());
        assertEquals(Status.ENROLLED, f.enroll("B").status());
        assertEquals(Status.ENROLLED, f.enroll("C").status());

        assertEquals(List.of("A", "B", "C"), f.enrolled());
        assertEquals(List.of(), f.waitlist());
    }

    @Test
    void capacityOfOneAdmitsExactlyOneLearner() {
        Fixture f = new Fixture(1).eligible("A", "B");

        assertEquals(Status.ENROLLED, f.enroll("A").status());
        assertEquals(Status.WAITLISTED, f.enroll("B").status());
    }

    @Test
    void offeringWithoutPrerequisitesEnrollsAnyKnownLearner() {
        Fixture f = new Fixture(Offering.of("C-201", 1));
        f.directory.register("A"); // has completed nothing

        assertEquals(Status.ENROLLED, f.enroll("A").status());
    }

    @Test
    void learnerWithExtraCompletedCoursesIsEligible() {
        Fixture f = new Fixture(1);
        f.directory.register("A", "C-101", "C-050", "C-300");

        assertEquals(Status.ENROLLED, f.enroll("A").status());
    }

    @Test
    void learnerMustHaveEveryPrerequisiteNotJustSome() {
        Fixture f = new Fixture(Offering.of("C-201", 5, "C-101", "C-102"));
        f.directory.register("partial", "C-101");
        f.directory.register("full", "C-101", "C-102");

        RegistrationResult partial = f.enroll("partial");
        RegistrationResult full = f.enroll("full");

        assertEquals(Status.WAITLISTED, partial.status());
        assertEquals(List.of("C-102"), partial.missingPrerequisites());
        assertEquals(Status.ENROLLED, full.status());
        assertEquals(List.of("full"), f.enrolled());
    }

    @Test
    void learnerIdsAreTrimmed() {
        Fixture f = new Fixture(2).eligible("A");

        assertEquals(Status.ENROLLED, f.enroll("  A  ").status());
        assertEquals(Status.ALREADY_ENROLLED, f.enroll("A").status());
        assertEquals(List.of("A"), f.enrolled());
    }

    // ------------------------------------------------------------------ AC2: full course

    @Test
    void eligibleLearnerOnFullCourseJoinsWaitlistOnce() {
        Fixture f = new Fixture(1).eligible("A", "B");
        f.enroll("A");

        RegistrationResult result = f.enroll("B");

        assertEquals(Status.WAITLISTED, result.status());
        assertEquals(1, result.waitlistPosition());
        assertEquals("Course is full. You are on the waitlist at position 1.", result.message());
        assertTrue(result.missingPrerequisites().isEmpty());
        assertEquals(List.of("A"), f.enrolled());
        assertEquals(List.of("B"), f.waitlist());
    }

    @Test
    void waitlistPositionsFollowRequestOrder() {
        Fixture f = new Fixture(1).eligible("A", "B", "C", "D");
        f.enroll("A");

        assertEquals(1, f.enroll("B").waitlistPosition());
        assertEquals(2, f.enroll("C").waitlistPosition());
        assertEquals(3, f.enroll("D").waitlistPosition());
        assertEquals(List.of("B", "C", "D"), f.waitlist());
    }

    @Test
    void duplicateEnrollWhileEnrolledReturnsAlreadyEnrolledAndChangesNothing() {
        Fixture f = new Fixture(2).eligible("A", "B");
        f.enrollAll("A", "B");
        OfferingSnapshot before = f.service.snapshot();

        RegistrationResult result = f.enroll("A");

        assertEquals(Status.ALREADY_ENROLLED, result.status());
        assertEquals("Already enrolled in C-201; nothing changed.", result.message());
        assertEquals(before, f.service.snapshot());
    }

    @Test
    void duplicateEnrollWhileWaitlistedCreatesNoSecondEntryAndKeepsPosition() {
        Fixture f = new Fixture(1).eligible("A", "B", "C");
        f.enrollAll("A", "B", "C");

        RegistrationResult result = f.enroll("B");

        assertEquals(Status.ALREADY_WAITLISTED, result.status());
        assertEquals(1, result.waitlistPosition());
        assertEquals(List.of("B", "C"), f.waitlist());
        assertEquals(List.of("A"), f.enrolled());
    }

    @Test
    void manyRepeatedRequestsStillLeaveOneRecord() {
        Fixture f = new Fixture(1).eligible("A", "B");
        f.enroll("A");
        f.enroll("B");

        for (int i = 0; i < 25; i++) {
            assertEquals(Status.ALREADY_ENROLLED, f.enroll("A").status());
            assertEquals(Status.ALREADY_WAITLISTED, f.enroll("B").status());
        }

        assertEquals(List.of("A"), f.enrolled());
        assertEquals(List.of("B"), f.waitlist());
    }

    @Test
    void duplicateRequestIsNotConfusedByCaseOrWhitespace() {
        Fixture f = new Fixture(1).eligible("A");
        f.enroll("A");

        assertEquals(Status.ALREADY_ENROLLED, f.enroll(" A").status());
        // case-sensitive: "a" is a different, unknown learner
        assertEquals(Status.UNKNOWN_LEARNER, f.enroll("a").status());
    }

    // ------------------------------------------------------------------ AC5: invalid requests

    @Test
    void nullBlankAndWhitespaceIdsAreInvalidAndChangeNothing() {
        Fixture f = new Fixture(1).eligible("A", "B");
        f.enrollAll("A", "B");
        OfferingSnapshot before = f.service.snapshot();

        for (String bad : new String[] {null, "", "   ", "\t", "\n"}) {
            RegistrationResult result = f.enroll(bad);
            assertEquals(Status.INVALID_REQUEST, result.status());
            assertEquals("", result.learnerId());
            assertEquals("Learner ID must not be blank; the request was ignored.", result.message());
        }

        assertEquals(before, f.service.snapshot());
    }

    @Test
    void unknownLearnerIsRejectedAndChangesNothing() {
        Fixture f = new Fixture(1).eligible("A", "B");
        f.enrollAll("A", "B");
        OfferingSnapshot before = f.service.snapshot();

        RegistrationResult result = f.enroll("ghost");

        assertEquals(Status.UNKNOWN_LEARNER, result.status());
        assertEquals("ghost", result.learnerId());
        assertEquals("Learner ghost is not known; the request was ignored.", result.message());
        assertEquals(before, f.service.snapshot());
    }

    @Test
    void unknownLearnerIsRejectedEvenWhenSeatsAreFree() {
        Fixture f = new Fixture(5);

        assertEquals(Status.UNKNOWN_LEARNER, f.enroll("ghost").status());
        assertEquals(List.of(), f.enrolled());
        assertEquals(List.of(), f.waitlist());
    }

    @Test
    void resultsAreImmutable() {
        Fixture f = new Fixture(1).eligible("A", "B");
        f.enroll("A");
        RegistrationResult result = f.enroll("B");

        assertThrows(UnsupportedOperationException.class, () -> result.promoted().add("X"));
        assertThrows(UnsupportedOperationException.class, () -> result.skipped().clear());
        assertThrows(UnsupportedOperationException.class, () -> result.missingPrerequisites().add("X"));
    }

    @Test
    void serviceRejectsNullConstructorArguments() {
        assertThrows(NullPointerException.class,
                () -> new CourseOfferingService(null, new InMemoryLearnerDirectory()));
        assertThrows(NullPointerException.class,
                () -> new CourseOfferingService(Offering.of("C-201", 1), null));
    }
}
