package com.example.waitlist;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;

/**
 * The single course offering this service manages (immutable).
 *
 * <p>A learner is eligible iff every prerequisite course ID is in their completed set. An empty
 * prerequisite set makes everyone eligible (design assumptions P1, P2).
 *
 * @param courseId      the offering's course ID (trimmed, non-blank)
 * @param capacity      number of seats, at least 1
 * @param prerequisites prerequisite course IDs; stored as an unmodifiable, sorted set
 */
public record Offering(String courseId, int capacity, Set<String> prerequisites) {

    /**
     * @throws IllegalArgumentException for a blank course ID, capacity below 1, null or blank
     *                                  prerequisites, or a course listed as its own prerequisite
     */
    public Offering {
        courseId = Ids.require(courseId, "courseId");
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be at least 1 but was " + capacity);
        }
        if (prerequisites == null) {
            throw new IllegalArgumentException("prerequisites must not be null (use an empty set for none)");
        }
        SortedSet<String> normalised = new TreeSet<>();
        for (String raw : prerequisites) {
            String prerequisite = Ids.require(raw, "prerequisite");
            if (prerequisite.equals(courseId)) {
                throw new IllegalArgumentException("a course cannot be its own prerequisite: " + prerequisite);
            }
            normalised.add(prerequisite);
        }
        prerequisites = Collections.unmodifiableSortedSet(normalised);
    }

    /** Convenience factory: {@code Offering.of("C-201", 2, "C-101")}. */
    public static Offering of(String courseId, int capacity, String... prerequisites) {
        Objects.requireNonNull(prerequisites, "prerequisites");
        return new Offering(courseId, capacity, new LinkedHashSet<>(Arrays.asList(prerequisites)));
    }

    /**
     * @param completedCourses the learner's completed course IDs
     * @return the prerequisites the learner has not completed, sorted; empty means eligible
     */
    public List<String> missingPrerequisites(Set<String> completedCourses) {
        Objects.requireNonNull(completedCourses, "completedCourses");
        return prerequisites.stream().filter(p -> !completedCourses.contains(p)).toList();
    }

    /** @return all prerequisites, sorted */
    List<String> prerequisiteList() {
        return List.copyOf(prerequisites);
    }
}
