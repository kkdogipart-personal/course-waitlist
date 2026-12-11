package com.example.waitlist;

import java.util.List;
import java.util.Objects;

/**
 * Immutable outcome of {@code enroll}, {@code drop} or {@code status}.
 *
 * @param status               what happened
 * @param learnerId            the trimmed learner ID the request referred to (empty if none was supplied)
 * @param message              human-readable explanation; for waitlisted learners it tells them where
 *                             they stand and, if ineligible, what they must complete
 * @param waitlistPosition     1-based position counting every waitlist entry (ineligible ones included);
 *                             0 if the learner is not on the waitlist
 * @param missingPrerequisites prerequisites the learner has not completed (sorted); empty if eligible
 * @param promoted             learners promoted from the waitlist during this call
 * @param skipped              ineligible waiters passed over during this call
 */
public record RegistrationResult(
        Status status,
        String learnerId,
        String message,
        int waitlistPosition,
        List<String> missingPrerequisites,
        List<String> promoted,
        List<SkippedLearner> skipped) {

    public RegistrationResult {
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(learnerId, "learnerId");
        Objects.requireNonNull(message, "message");
        if (waitlistPosition < 0) {
            throw new IllegalArgumentException("waitlistPosition must not be negative");
        }
        missingPrerequisites = List.copyOf(missingPrerequisites);
        promoted = List.copyOf(promoted);
        skipped = List.copyOf(skipped);
    }

    /** A result that carries no waitlist position, eligibility detail or promotions. */
    static RegistrationResult simple(Status status, String learnerId, String message) {
        return new RegistrationResult(status, learnerId, message, 0, List.of(), List.of(), List.of());
    }
}
