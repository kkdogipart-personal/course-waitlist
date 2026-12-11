package com.example.waitlist;

import java.util.List;
import java.util.Objects;

/**
 * A waitlisted learner who was passed over during a promotion pass because they were not eligible.
 * They keep their place in the queue. The message is returned as data so a caller can deliver it.
 *
 * @param learnerId            the skipped learner
 * @param missingPrerequisites the prerequisites they have not completed, sorted
 * @param message              text suitable for showing to the learner
 */
public record SkippedLearner(String learnerId, List<String> missingPrerequisites, String message) {

    public SkippedLearner {
        Objects.requireNonNull(learnerId, "learnerId");
        Objects.requireNonNull(message, "message");
        missingPrerequisites = List.copyOf(missingPrerequisites);
    }
}
