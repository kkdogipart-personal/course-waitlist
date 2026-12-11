package com.example.waitlist;

import java.util.List;

/**
 * A consistent, immutable view of the offering taken under the service lock.
 *
 * @param courseId the offering's course ID
 * @param capacity number of seats
 * @param enrolled learners holding a seat, in enrollment order
 * @param waitlist waitlisted learners in queue order, ineligible entries included
 */
public record OfferingSnapshot(String courseId, int capacity, List<String> enrolled, List<String> waitlist) {

    public OfferingSnapshot {
        enrolled = List.copyOf(enrolled);
        waitlist = List.copyOf(waitlist);
    }

    /** @return seats not currently held */
    public int availableSeats() {
        return capacity - enrolled.size();
    }

    /** @return true when every seat is held */
    public boolean isFull() {
        return availableSeats() == 0;
    }
}
