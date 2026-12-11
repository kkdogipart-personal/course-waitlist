package com.example.waitlist;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

/**
 * Behaviour when the learner directory misbehaves or changes under the service's feet. These pin
 * decisions made after the independent code review (docs/AI_USAGE_RECORD.md).
 */
class DirectoryEdgeCasesTest {

    private static final String PREREQ = "C-101";

    /** A directory whose answers tests can change, make fail, or hook into. */
    private static final class ControlledDirectory implements LearnerDirectory {
        final Map<String, Set<String>> records = new ConcurrentHashMap<>();
        final AtomicBoolean failing = new AtomicBoolean(false);
        final Map<String, Runnable> onLookup = new ConcurrentHashMap<>();

        void register(String id, boolean eligible) {
            records.put(id, eligible ? Set.of(PREREQ) : Set.of());
        }

        @Override
        public Optional<Set<String>> completedCourses(String learnerId) {
            if (failing.get()) {
                throw new IllegalStateException("directory unavailable");
            }
            Runnable hook = onLookup.get(learnerId);
            if (hook != null) {
                hook.run();
            }
            return Optional.ofNullable(records.get(learnerId));
        }
    }

    private static CourseOfferingService service(int capacity, ControlledDirectory directory) {
        return new CourseOfferingService(Offering.of("C-201", capacity, PREREQ), directory);
    }

    // ------------------------------------------------------------------ a failing directory fails closed

    @Test
    void directoryFailureDuringADropStillReturnsDroppedAndNeverPromotesOnUnreadableData() {
        ControlledDirectory directory = new ControlledDirectory();
        directory.register("A", true);
        directory.register("B", true);
        CourseOfferingService service = service(1, directory);
        service.enroll("A");
        service.enroll("B"); // waitlisted: course is full
        directory.failing.set(true);

        RegistrationResult result = service.drop("A");

        assertEquals(Status.DROPPED, result.status(), "the drop itself must not be lost");
        assertEquals(List.of(), result.promoted(), "nobody is promoted on data that could not be read");
        assertEquals(List.of("B"), ids(result.skipped()), "B is reported as skipped, not lost");
        assertEquals(List.of(), service.snapshot().enrolled());
        assertEquals(List.of("B"), service.snapshot().waitlist(), "B keeps their place");

        // The directory recovers; the pass can be re-run and B is promoted.
        directory.failing.set(false);
        PromotionReport report = service.processWaitlist();

        assertEquals(List.of("B"), report.promoted());
        assertEquals(List.of("B"), service.snapshot().enrolled());
        assertEquals(List.of(), service.snapshot().waitlist());
    }

    @Test
    void directoryFailureWhenLookingUpANewLearnerThrowsBeforeChangingAnything() {
        ControlledDirectory directory = new ControlledDirectory();
        directory.register("A", true);
        directory.register("B", true);
        CourseOfferingService service = service(1, directory);
        service.enroll("A");
        service.enroll("B");
        OfferingSnapshot before = service.snapshot();
        directory.failing.set(true);

        assertThrows(IllegalStateException.class, () -> service.enroll("N"));

        assertEquals(before, service.snapshot(), "a failed lookup must leave state untouched");
    }

    @Test
    void statusStillAnswersWhenTheDirectoryIsDown() {
        ControlledDirectory directory = new ControlledDirectory();
        directory.register("A", true);
        directory.register("B", true);
        CourseOfferingService service = service(1, directory);
        service.enroll("A");
        service.enroll("B");
        directory.failing.set(true);

        RegistrationResult result = service.status("B");

        assertEquals(Status.WAITLISTED, result.status());
        assertEquals(1, result.waitlistPosition());
        assertEquals("Your learner record could not be verified, so you cannot be promoted until it is.",
                result.message());
    }

    // ------------------------------------------------------------------ eligibility is read as late as possible

    @Test
    void aNewLearnersEligibilityIsReadAfterThePromotionPass() {
        ControlledDirectory directory = new ControlledDirectory();
        directory.register("X", false); // ineligible waiter
        directory.register("N", false); // the newcomer, ineligible when they ask
        CourseOfferingService service = service(2, directory);
        service.enroll("X"); // waits although seats are free
        // While the promotion pass is looking at X, N completes the prerequisite (as another thread could).
        directory.onLookup.put("X", () -> directory.register("N", true));

        RegistrationResult result = service.enroll("N");

        assertEquals(Status.ENROLLED, result.status(),
                "N's eligibility must be read after the pass, so N is enrolled on current data");
        assertEquals(List.of("N"), service.snapshot().enrolled());
        assertEquals(List.of("X"), service.snapshot().waitlist());
    }

    // ------------------------------------------------------------------ registered learners are never "unknown"

    @Test
    void anEnrolledLearnerWhoseRecordVanishesIsStillReportedAsAlreadyEnrolled() {
        ControlledDirectory directory = new ControlledDirectory();
        directory.register("A", true);
        CourseOfferingService service = service(2, directory);
        service.enroll("A");
        directory.records.remove("A");

        RegistrationResult result = service.enroll("A");

        assertEquals(Status.ALREADY_ENROLLED, result.status());
        assertEquals(List.of("A"), service.snapshot().enrolled());
    }

    @Test
    void aGenuinelyNewUnknownLearnerIsStillRejectedAndNothingChanges() {
        ControlledDirectory directory = new ControlledDirectory();
        directory.register("X", false);
        CourseOfferingService service = service(2, directory);
        service.enroll("X");
        OfferingSnapshot before = service.snapshot();

        RegistrationResult result = service.enroll("ghost");

        assertEquals(Status.UNKNOWN_LEARNER, result.status());
        assertEquals(before, service.snapshot(), "an unknown learner must not even trigger a promotion pass");
    }

    // ------------------------------------------------------------------ a waitlisted "duplicate" can promote others

    @Test
    void aRepeatRequestFromAWaitlistedLearnerRunsThePassAndMayPromoteSomeoneElse() {
        // Documented exception to "duplicates change nothing" (DESIGN.md R5, I6, section 8.1 row 4).
        Fixture f = new Fixture(1).eligible("A").ineligible("D", "E");
        f.enrollAll("A", "D", "E");
        f.drop("A"); // seat open; D and E both ineligible
        f.complete("E"); // E became eligible, but nothing has promoted them yet

        RegistrationResult result = f.enroll("D"); // D asks again

        assertEquals(Status.ALREADY_WAITLISTED, result.status());
        assertEquals(List.of("E"), result.promoted(), "E is promoted as a side effect of D's repeat request");
        assertEquals(List.of("E"), f.enrolled());
        assertEquals(List.of("D"), f.waitlist(), "D is unchanged: still waitlisted, no second record");
    }

    private static List<String> ids(List<SkippedLearner> skipped) {
        return skipped.stream().map(SkippedLearner::learnerId).toList();
    }
}
