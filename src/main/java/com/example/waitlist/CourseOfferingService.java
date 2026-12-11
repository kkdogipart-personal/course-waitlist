package com.example.waitlist;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Enrollment, dropping and FIFO waitlist promotion for one course offering.
 *
 * <h2>Policy: skip over, retain position</h2>
 * An ineligible learner may wait on the waitlist but is never enrolled or promoted while ineligible.
 * When a seat is available the earliest <em>eligible</em> waiter is promoted; ineligible waiters ahead
 * of them are passed over and keep their place, so they are promoted later once they are eligible and
 * a seat is free. {@link #fillSeats()} is the only code that decides who is promoted, so the policy
 * is applied identically whatever triggers it.
 *
 * <h2>Concurrency</h2>
 * All state is guarded by one private lock; every public operation is atomic with respect to the
 * others. "FIFO" under concurrency means the order in which the lock was acquired.
 *
 * <p>See {@code docs/DESIGN.md} for the full specification; section references below point there.
 */
public final class CourseOfferingService {

    private final Offering offering;
    private final LearnerDirectory directory;

    private final Object lock = new Object();
    // Both collections are guarded by lock. Insertion order is the FIFO order (assumption W1).
    private final Set<String> enrolled = new LinkedHashSet<>();
    private final Set<String> waitlist = new LinkedHashSet<>();

    public CourseOfferingService(Offering offering, LearnerDirectory directory) {
        this.offering = Objects.requireNonNull(offering, "offering");
        this.directory = Objects.requireNonNull(directory, "directory");
    }

    /**
     * Requests a seat (design §8.1). Never throws for a bad request; the result says what happened.
     *
     * <ol>
     *   <li>blank ID: {@link Status#INVALID_REQUEST}</li>
     *   <li>already enrolled: {@link Status#ALREADY_ENROLLED}</li>
     *   <li>already waitlisted: run the promotion pass; {@link Status#ENROLLED} if it promoted this
     *       learner, otherwise {@link Status#ALREADY_WAITLISTED}</li>
     *   <li>new learner not in the directory: {@link Status#UNKNOWN_LEARNER}</li>
     *   <li>new learner: run the promotion pass first (so nobody overtakes a now-eligible waiter),
     *       then {@link Status#ENROLLED} if a seat is free and the learner is eligible, otherwise
     *       {@link Status#WAITLISTED}</li>
     * </ol>
     *
     * <p>Only the directory lookup for a brand-new learner can throw (if the directory itself fails);
     * it happens before anything is changed. Failures while the promotion pass evaluates waiters are
     * absorbed, see {@link #eligibilityOf}.
     */
    public RegistrationResult enroll(String learnerId) {
        String id = Ids.normalise(learnerId);
        if (id == null) {
            return invalidRequest();
        }
        synchronized (lock) {
            // A learner who already holds a place is never "unknown", whatever the directory says now.
            if (enrolled.contains(id)) {
                return RegistrationResult.simple(Status.ALREADY_ENROLLED, id,
                        "Already enrolled in " + offering.courseId() + "; nothing changed.");
            }
            if (waitlist.contains(id)) {
                return repeatRequestFromWaitlistedLearner(id);
            }
            if (directory.completedCourses(id).isEmpty()) {
                return RegistrationResult.simple(Status.UNKNOWN_LEARNER, id,
                        "Learner " + id + " is not known; the request was ignored.");
            }
            return enrollNewLearner(id);
        }
    }

    /**
     * Releases a learner's place (design §8.2). Dropping an enrolled learner frees a seat and runs the
     * promotion pass; dropping a waitlisted learner just leaves the queue. A learner who is neither
     * (including a repeated drop) gets {@link Status#NOT_REGISTERED} and nothing changes.
     */
    public RegistrationResult drop(String learnerId) {
        String id = Ids.normalise(learnerId);
        if (id == null) {
            return invalidRequest();
        }
        synchronized (lock) {
            if (enrolled.remove(id)) {
                PromotionReport report = fillSeats();
                return new RegistrationResult(Status.DROPPED, id, droppedMessage(report), 0,
                        List.of(), report.promoted(), report.skipped());
            }
            if (waitlist.remove(id)) {
                return RegistrationResult.simple(Status.LEFT_WAITLIST, id,
                        "Removed from the waitlist for " + offering.courseId() + ".");
            }
            return RegistrationResult.simple(Status.NOT_REGISTERED, id,
                    "Learner " + id + " is neither enrolled nor waitlisted for " + offering.courseId()
                            + "; nothing changed.");
        }
    }

    /**
     * Runs the promotion pass (design §8.4). Call this when learner eligibility changed outside the
     * service while a seat is free; nothing else would otherwise trigger a promotion until the next
     * enroll or drop.
     */
    public PromotionReport processWaitlist() {
        synchronized (lock) {
            return fillSeats();
        }
    }

    /**
     * Read-only lookup of where a learner stands (design §8.5). Never promotes anyone. Returns
     * {@link Status#ENROLLED}, {@link Status#WAITLISTED} (with position, missing prerequisites and the
     * "you are next only if you become eligible" message where it applies), {@link Status#NOT_REGISTERED}
     * or {@link Status#INVALID_REQUEST}.
     */
    public RegistrationResult status(String learnerId) {
        String id = Ids.normalise(learnerId);
        if (id == null) {
            return invalidRequest();
        }
        synchronized (lock) {
            if (enrolled.contains(id)) {
                return RegistrationResult.simple(Status.ENROLLED, id, "Enrolled in " + offering.courseId() + ".");
            }
            if (waitlist.contains(id)) {
                Eligibility eligibility = eligibilityOf(id);
                int position = positionOf(id);
                return waitlistedResult(Status.WAITLISTED, id, position, eligibility, PromotionReport.none());
            }
            return RegistrationResult.simple(Status.NOT_REGISTERED, id,
                    "Learner " + id + " is neither enrolled nor waitlisted for " + offering.courseId() + ".");
        }
    }

    /** A consistent view of the current enrollment and waitlist. */
    public OfferingSnapshot snapshot() {
        synchronized (lock) {
            return new OfferingSnapshot(offering.courseId(), offering.capacity(),
                    new ArrayList<>(enrolled), new ArrayList<>(waitlist));
        }
    }

    /** @return the offering this service manages */
    public Offering offering() {
        return offering;
    }

    // ---------------------------------------------------------------- internals (lock must be held)

    private RegistrationResult repeatRequestFromWaitlistedLearner(String id) {
        PromotionReport report = fillSeats();
        if (enrolled.contains(id)) {
            return new RegistrationResult(Status.ENROLLED, id,
                    "Enrolled in " + offering.courseId() + " from the waitlist.", 0,
                    List.of(), report.promoted(), report.skipped());
        }
        return waitlistedResult(Status.ALREADY_WAITLISTED, id, positionOf(id), eligibilityOf(id), report);
    }

    private RegistrationResult enrollNewLearner(String id) {
        // Run the pass first so a waiter who has become eligible cannot be overtaken (invariant I5).
        PromotionReport report = fillSeats();
        // Read the newcomer's eligibility only now, after the pass, so it is as current as the waiters'.
        Eligibility eligibility = eligibilityOf(id);
        if (hasFreeSeat() && eligibility.eligible()) {
            enrolled.add(id);
            return new RegistrationResult(Status.ENROLLED, id, "Enrolled in " + offering.courseId() + ".", 0,
                    List.of(), report.promoted(), report.skipped());
        }
        // Either the course is full, or the learner is ineligible: wait in the queue (assumption W2).
        waitlist.add(id);
        return waitlistedResult(Status.WAITLISTED, id, waitlist.size(), eligibility, report);
    }

    /**
     * The only place that decides who is promoted (design §8.3). One pass, front to back; each waiter
     * is evaluated at most once using current directory data. Eligible waiters are promoted in queue
     * order while seats remain; ineligible waiters are passed over untouched.
     */
    private PromotionReport fillSeats() {
        List<String> promoted = new ArrayList<>();
        List<SkippedLearner> skipped = new ArrayList<>();
        Iterator<String> queue = waitlist.iterator();
        while (hasFreeSeat() && queue.hasNext()) {
            String waiter = queue.next();
            Eligibility eligibility = eligibilityOf(waiter);
            if (eligibility.eligible()) {
                queue.remove();
                enrolled.add(waiter);
                promoted.add(waiter);
            } else {
                skipped.add(new SkippedLearner(waiter, eligibility.missing(), skippedMessage(eligibility)));
            }
        }
        return new PromotionReport(promoted, skipped);
    }

    private boolean hasFreeSeat() {
        return enrolled.size() < offering.capacity();
    }

    private int positionOf(String id) {
        int position = 1;
        for (String waiter : waitlist) {
            if (waiter.equals(id)) {
                return position;
            }
            position++;
        }
        throw new IllegalStateException("learner is not on the waitlist: " + id);
    }

    /**
     * Current eligibility of a learner. Fails closed: if the directory has no record, or throws, the
     * learner is treated as unresolved and ineligible, so nobody is ever promoted on data that could not
     * be read. A failing directory therefore cannot abort a promotion pass half way or lose the result of
     * the drop that triggered it; the pass simply skips that learner and {@link #processWaitlist()} can
     * be run again once the directory recovers.
     */
    private Eligibility eligibilityOf(String id) {
        Optional<Set<String>> completed;
        try {
            completed = directory.completedCourses(id);
        } catch (RuntimeException directoryFailure) {
            completed = Optional.empty();
        }
        if (completed.isEmpty()) {
            return new Eligibility(false, offering.prerequisiteList(), true);
        }
        return evaluate(completed.get());
    }

    private Eligibility evaluate(Set<String> completed) {
        List<String> missing = offering.missingPrerequisites(completed);
        return new Eligibility(missing.isEmpty(), missing, false);
    }

    /** Eligibility at one moment. {@code unresolved} marks a learner record the directory could not find. */
    private record Eligibility(boolean eligible, List<String> missing, boolean unresolved) {
    }

    // ---------------------------------------------------------------- results and messages

    private RegistrationResult invalidRequest() {
        return RegistrationResult.simple(Status.INVALID_REQUEST, "",
                "Learner ID must not be blank; the request was ignored.");
    }

    private RegistrationResult waitlistedResult(Status status, String id, int position,
                                                Eligibility eligibility, PromotionReport report) {
        return new RegistrationResult(status, id, waitlistMessage(position, eligibility), position,
                eligibility.missing(), report.promoted(), report.skipped());
    }

    private String waitlistMessage(int position, Eligibility eligibility) {
        if (eligibility.unresolved()) {
            return "Your learner record could not be verified, so you cannot be promoted until it is.";
        }
        if (eligibility.eligible()) {
            if (hasFreeSeat()) {
                return "A seat is available and you are eligible. You are at position " + position
                        + " and will be enrolled when the waitlist is next processed.";
            }
            return "Course is full. You are on the waitlist at position " + position + ".";
        }
        String needed = String.join(", ", eligibility.missing());
        if (position == 1) {
            return "You are first in the waitlist, but you can be enrolled only once you complete: " + needed
                    + ". Until then, eligible learners behind you are offered open seats first.";
        }
        return "You are on the waitlist at position " + position
                + " but cannot be promoted until you complete: " + needed + ".";
    }

    private String skippedMessage(Eligibility eligibility) {
        if (eligibility.unresolved()) {
            return "A seat was available and you were considered for it, but your learner record could not"
                    + " be verified. Your place in the waitlist is kept.";
        }
        return "A seat was available and you were considered for it, but you are not eligible. Your place in"
                + " the waitlist is kept. Complete: " + String.join(", ", eligibility.missing())
                + " to be considered for the next opening.";
    }

    private String droppedMessage(PromotionReport report) {
        String base = "Dropped from " + offering.courseId() + ". ";
        if (!report.promoted().isEmpty()) {
            return base + "Promoted from the waitlist: " + String.join(", ", report.promoted()) + ".";
        }
        if (!report.skipped().isEmpty()) {
            return base + "No eligible learner was waiting; ineligible learners keep their place.";
        }
        return base + "The seat is open.";
    }
}
