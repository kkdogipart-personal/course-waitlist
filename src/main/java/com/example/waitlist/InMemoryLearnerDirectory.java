package com.example.waitlist;

import java.util.Collections;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Thread-safe in-memory {@link LearnerDirectory}. Completed-course sets are immutable and replaced
 * wholesale on update, so readers never observe a half-updated set.
 *
 * <p>{@link #markCompleted} lets tests and the CLI simulate a learner becoming eligible.
 */
public final class InMemoryLearnerDirectory implements LearnerDirectory {

    private final ConcurrentMap<String, Set<String>> completedByLearner = new ConcurrentHashMap<>();

    /**
     * Registers a learner, replacing any previous record for the same ID.
     *
     * @throws IllegalArgumentException if an ID is null or blank
     */
    public void register(String learnerId, String... completedCourses) {
        String id = Ids.require(learnerId, "learnerId");
        if (completedCourses == null) {
            throw new IllegalArgumentException("completedCourses must not be null");
        }
        Set<String> completed = new HashSet<>();
        for (String course : completedCourses) {
            completed.add(Ids.require(course, "completed course"));
        }
        completedByLearner.put(id, Collections.unmodifiableSet(completed));
    }

    /**
     * Records that a registered learner has completed a course.
     *
     * @throws IllegalArgumentException if an ID is blank or the learner is not registered
     */
    public void markCompleted(String learnerId, String courseId) {
        String id = Ids.require(learnerId, "learnerId");
        String course = Ids.require(courseId, "courseId");
        Set<String> updated = completedByLearner.computeIfPresent(id, (key, current) -> {
            Set<String> next = new HashSet<>(current);
            next.add(course);
            return Collections.unmodifiableSet(next);
        });
        if (updated == null) {
            throw new IllegalArgumentException("unknown learner: " + id);
        }
    }

    @Override
    public Optional<Set<String>> completedCourses(String learnerId) {
        if (learnerId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(completedByLearner.get(learnerId));
    }
}
