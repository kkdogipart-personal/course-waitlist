package com.example.waitlist;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class InMemoryLearnerDirectoryTest {

    private final InMemoryLearnerDirectory directory = new InMemoryLearnerDirectory();

    @Test
    void unknownLearnerIsEmpty() {
        assertEquals(Optional.empty(), directory.completedCourses("nobody"));
        assertEquals(Optional.empty(), directory.completedCourses(null));
    }

    @Test
    void registeredLearnerReturnsCompletedCourses() {
        directory.register("A", "C-101", "C-102");
        assertEquals(Set.of("C-101", "C-102"), directory.completedCourses("A").orElseThrow());
    }

    @Test
    void learnerWithNothingCompletedIsKnownButEmpty() {
        directory.register("A");
        assertTrue(directory.completedCourses("A").orElseThrow().isEmpty());
    }

    @Test
    void registerTrimsIds() {
        directory.register("  A  ", " C-101 ");
        assertEquals(Set.of("C-101"), directory.completedCourses("A").orElseThrow());
    }

    @Test
    void lookupIsExactAndCaseSensitive() {
        directory.register("A");
        assertFalse(directory.completedCourses("a").isPresent());
    }

    @Test
    void registerRejectsBlankIds() {
        assertThrows(IllegalArgumentException.class, () -> directory.register(null));
        assertThrows(IllegalArgumentException.class, () -> directory.register("  "));
        assertThrows(IllegalArgumentException.class, () -> directory.register("A", ""));
        assertThrows(IllegalArgumentException.class, () -> directory.register("A", (String[]) null));
    }

    @Test
    void registerReplacesAnExistingRecord() {
        directory.register("A", "C-101");
        directory.register("A");
        assertTrue(directory.completedCourses("A").orElseThrow().isEmpty());
    }

    @Test
    void markCompletedAddsToTheSet() {
        directory.register("A", "C-101");
        directory.markCompleted("A", "C-102");
        assertEquals(Set.of("C-101", "C-102"), directory.completedCourses("A").orElseThrow());
    }

    @Test
    void markCompletedIsIdempotent() {
        directory.register("A");
        directory.markCompleted("A", "C-101");
        directory.markCompleted("A", "C-101");
        assertEquals(Set.of("C-101"), directory.completedCourses("A").orElseThrow());
    }

    @Test
    void markCompletedRejectsUnknownLearnerAndBlankIds() {
        assertThrows(IllegalArgumentException.class, () -> directory.markCompleted("ghost", "C-101"));
        directory.register("A");
        assertThrows(IllegalArgumentException.class, () -> directory.markCompleted("A", " "));
        assertThrows(IllegalArgumentException.class, () -> directory.markCompleted(null, "C-101"));
    }

    @Test
    void returnedSetCannotBeModifiedAndEarlierReadsAreNotAffectedByUpdates() {
        directory.register("A", "C-101");
        Set<String> before = directory.completedCourses("A").orElseThrow();
        assertThrows(UnsupportedOperationException.class, () -> before.add("C-999"));
        directory.markCompleted("A", "C-102");
        assertEquals(Set.of("C-101"), before);
    }
}
