package com.example.waitlist;

import java.util.Optional;
import java.util.Set;

/**
 * Read-only port through which the service learns what a learner has completed. It stands in for
 * the identity / records systems that are out of scope.
 *
 * <p>Implementations must be thread-safe and must never call back into the service.
 */
@FunctionalInterface
public interface LearnerDirectory {

    /**
     * @param learnerId a trimmed, non-blank learner ID
     * @return the learner's completed course IDs, or an empty {@code Optional} if the learner is unknown
     */
    Optional<Set<String>> completedCourses(String learnerId);
}
