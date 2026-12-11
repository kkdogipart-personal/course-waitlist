package com.example.waitlist;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The immutable result types protect themselves: defensive copies, null and range checks. */
class ResultTypesTest {

    @Test
    void registrationResultCopiesItsListsAndRejectsBadValues() {
        List<String> promoted = new ArrayList<>(List.of("B"));
        RegistrationResult result = new RegistrationResult(Status.DROPPED, "A", "m", 0,
                List.of(), promoted, List.of());
        promoted.add("C");

        assertEquals(List.of("B"), result.promoted(), "later changes to the caller's list are not visible");
        assertThrows(NullPointerException.class,
                () -> new RegistrationResult(null, "A", "m", 0, List.of(), List.of(), List.of()));
        assertThrows(NullPointerException.class,
                () -> new RegistrationResult(Status.ENROLLED, null, "m", 0, List.of(), List.of(), List.of()));
        assertThrows(NullPointerException.class,
                () -> new RegistrationResult(Status.ENROLLED, "A", null, 0, List.of(), List.of(), List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new RegistrationResult(Status.ENROLLED, "A", "m", -1, List.of(), List.of(), List.of()));
    }

    @Test
    void skippedLearnerAndPromotionReportAreImmutable() {
        List<String> missing = new ArrayList<>(List.of("C-101"));
        SkippedLearner skipped = new SkippedLearner("D", missing, "msg");
        missing.add("C-102");

        assertEquals(List.of("C-101"), skipped.missingPrerequisites());
        assertThrows(UnsupportedOperationException.class, () -> skipped.missingPrerequisites().add("x"));
        assertThrows(NullPointerException.class, () -> new SkippedLearner(null, List.of(), "msg"));
        assertThrows(NullPointerException.class, () -> new SkippedLearner("D", List.of(), null));

        PromotionReport report = new PromotionReport(new ArrayList<>(List.of("E")), List.of(skipped));
        assertThrows(UnsupportedOperationException.class, () -> report.promoted().add("x"));
        assertThrows(UnsupportedOperationException.class, () -> report.skipped().clear());
    }

    @Test
    void snapshotsAreImmutableAndReportFreeSeats() {
        List<String> enrolled = new ArrayList<>(List.of("A"));
        OfferingSnapshot snapshot = new OfferingSnapshot("C-201", 2, enrolled, List.of("D"));
        enrolled.add("B");

        assertEquals(List.of("A"), snapshot.enrolled());
        assertEquals(1, snapshot.availableSeats());
        assertFalse(snapshot.isFull());
        assertTrue(new OfferingSnapshot("C-201", 1, List.of("A"), List.of()).isFull());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.waitlist().add("x"));
    }

    @Test
    void snapshotsReturnedByTheServiceAreDetachedFromLiveState() {
        Fixture f = new Fixture(1).eligible("A", "B");
        f.enroll("A");
        OfferingSnapshot before = f.service.snapshot();

        f.enroll("B");

        assertEquals(List.of(), before.waitlist(), "an earlier snapshot does not change");
        assertEquals(List.of("B"), f.waitlist());
    }
}
