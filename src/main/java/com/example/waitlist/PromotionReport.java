package com.example.waitlist;

import java.util.List;

/**
 * What one promotion pass did.
 *
 * @param promoted learners moved from the waitlist to enrolled, in the order promoted
 * @param skipped  ineligible waiters examined and passed over (they keep their position)
 */
public record PromotionReport(List<String> promoted, List<SkippedLearner> skipped) {

    public PromotionReport {
        promoted = List.copyOf(promoted);
        skipped = List.copyOf(skipped);
    }

    /** A pass that promoted and skipped nobody. */
    static PromotionReport none() {
        return new PromotionReport(List.of(), List.of());
    }
}
