package com.example.waitlist;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Offering configuration and the prerequisite rule (design P1, P2, R6). */
class OfferingTest {

    @Test
    void validOfferingIsCreatedWithTrimmedIds() {
        Offering offering = Offering.of("  C-201 ", 3, " C-101 ");
        assertEquals("C-201", offering.courseId());
        assertEquals(3, offering.capacity());
        assertEquals(Set.of("C-101"), offering.prerequisites());
    }

    @Test
    void capacityOfOneIsAllowed() {
        assertEquals(1, Offering.of("C-201", 1).capacity());
    }

    @Test
    void capacityBelowOneIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> Offering.of("C-201", 0));
        assertThrows(IllegalArgumentException.class, () -> Offering.of("C-201", -5));
    }

    @Test
    void blankOrNullCourseIdIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> Offering.of(null, 1));
        assertThrows(IllegalArgumentException.class, () -> Offering.of("", 1));
        assertThrows(IllegalArgumentException.class, () -> Offering.of("   ", 1));
    }

    @Test
    void nullPrerequisiteSetIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new Offering("C-201", 1, null));
    }

    @Test
    void blankOrNullPrerequisiteIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> Offering.of("C-201", 1, ""));
        assertThrows(IllegalArgumentException.class, () -> Offering.of("C-201", 1, "C-101", "  "));
        Set<String> withNull = new HashSet<>();
        withNull.add(null);
        assertThrows(IllegalArgumentException.class, () -> new Offering("C-201", 1, withNull));
    }

    @Test
    void courseCannotBeItsOwnPrerequisite() {
        assertThrows(IllegalArgumentException.class, () -> Offering.of("C-201", 1, "C-201"));
        assertThrows(IllegalArgumentException.class, () -> Offering.of("C-201", 1, " C-201 "));
    }

    @Test
    void prerequisitesAreCopiedAndUnmodifiable() {
        Set<String> source = new HashSet<>(Set.of("C-101"));
        Offering offering = new Offering("C-201", 1, source);
        source.add("C-999"); // changing the caller's set must not change the offering
        assertEquals(Set.of("C-101"), offering.prerequisites());
        assertThrows(UnsupportedOperationException.class, () -> offering.prerequisites().add("C-999"));
    }

    @Test
    void duplicatePrerequisitesCollapse() {
        assertEquals(Set.of("C-101"), Offering.of("C-201", 1, "C-101", "C-101").prerequisites());
    }

    @Test
    void noPrerequisitesMeansEveryoneIsEligible() {
        Offering offering = Offering.of("C-201", 1);
        assertTrue(offering.missingPrerequisites(Set.of()).isEmpty());
    }

    @Test
    void learnerMustHaveCompletedEveryPrerequisite() {
        Offering offering = Offering.of("C-201", 1, "C-103", "C-101", "C-102");
        assertEquals(List.of("C-101", "C-102", "C-103"), offering.missingPrerequisites(Set.of()));
        assertEquals(List.of("C-102", "C-103"), offering.missingPrerequisites(Set.of("C-101")));
        assertEquals(List.of("C-103"), offering.missingPrerequisites(Set.of("C-101", "C-102")));
        assertTrue(offering.missingPrerequisites(Set.of("C-101", "C-102", "C-103")).isEmpty());
    }

    @Test
    void extraCompletedCoursesDoNotHurt() {
        Offering offering = Offering.of("C-201", 1, "C-101");
        assertTrue(offering.missingPrerequisites(Set.of("C-101", "C-050", "C-300")).isEmpty());
    }

    @Test
    void prerequisiteMatchingIsCaseSensitive() {
        Offering offering = Offering.of("C-201", 1, "C-101");
        assertEquals(List.of("C-101"), offering.missingPrerequisites(Set.of("c-101")));
    }
}
