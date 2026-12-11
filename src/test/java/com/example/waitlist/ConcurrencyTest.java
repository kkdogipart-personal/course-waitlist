package com.example.waitlist;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.RepetitionInfo;
import org.junit.jupiter.api.Timeout;

/**
 * Focused concurrency tests (acceptance criterion 6; design §10). All assertions are on counts and
 * invariants, which hold whatever order the scheduler picks, so the tests are deterministic in what
 * they assert even though the interleaving is not.
 *
 * <p>Every worker thread is released at the same instant by a latch to maximise contention.
 */
@Timeout(value = 60, unit = TimeUnit.SECONDS)
class ConcurrencyTest {

    private static final int REPEATS = 20;

    /** Runs {@code threads} tasks released simultaneously; rethrows any task failure. */
    private static <T> List<T> runTogether(int threads, IntFunction<Callable<T>> taskFor) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            CountDownLatch ready = new CountDownLatch(threads);
            CountDownLatch go = new CountDownLatch(1);
            List<Future<T>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                Callable<T> work = taskFor.apply(i);
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return work.call();
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS), "workers did not all start");
            go.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private static long count(List<RegistrationResult> results, Status status) {
        return results.stream().filter(r -> r.status() == status).count();
    }

    // ------------------------------------------------------------------ capacity

    @RepeatedTest(REPEATS)
    void manyThreadsEnrollingDistinctLearnersNeverExceedCapacity() throws Exception {
        int learners = 64;
        int capacity = 10;
        Fixture f = new Fixture(capacity);
        for (int i = 0; i < learners; i++) {
            f.eligible("L" + i);
        }

        List<RegistrationResult> results = runTogether(learners, i -> () -> f.service.enroll("L" + i));

        assertEquals(capacity, count(results, Status.ENROLLED));
        assertEquals(learners - capacity, count(results, Status.WAITLISTED));
        Set<Integer> positions = results.stream().filter(r -> r.status() == Status.WAITLISTED)
                .map(RegistrationResult::waitlistPosition).collect(Collectors.toSet());
        assertEquals(IntStream.rangeClosed(1, learners - capacity).boxed().collect(Collectors.toSet()), positions,
                "every waitlisted learner got a distinct position 1..n");
        OfferingSnapshot snapshot = f.service.snapshot();
        assertEquals(capacity, snapshot.enrolled().size());
        assertEquals(learners - capacity, snapshot.waitlist().size());
        Set<String> everyone = new HashSet<>(snapshot.enrolled());
        everyone.addAll(snapshot.waitlist());
        assertEquals(learners, everyone.size(), "each learner appears exactly once overall");
        Invariants.assertAll(f.service, f.directory);
    }

    @RepeatedTest(REPEATS)
    void ineligibleLearnersAreNeverEnrolledEvenWithPlentyOfSeats() throws Exception {
        int each = 32;
        Fixture f = new Fixture(1000);
        for (int i = 0; i < each; i++) {
            f.eligible("E" + i);
            f.ineligible("I" + i);
        }

        runTogether(2 * each, i -> () -> f.service.enroll(i < each ? "E" + i : "I" + (i - each)));

        OfferingSnapshot snapshot = f.service.snapshot();
        assertEquals(each, snapshot.enrolled().size());
        assertTrue(snapshot.enrolled().stream().allMatch(id -> id.startsWith("E")));
        assertEquals(each, snapshot.waitlist().size());
        assertTrue(snapshot.waitlist().stream().allMatch(id -> id.startsWith("I")));
        Invariants.assertAll(f.service, f.directory);
    }

    // ------------------------------------------------------------------ duplicates

    @RepeatedTest(REPEATS)
    void manyThreadsEnrollingTheSameLearnerCreateOneRecord() throws Exception {
        Fixture f = new Fixture(5).eligible("A");

        List<RegistrationResult> results = runTogether(32, i -> () -> f.service.enroll("A"));

        assertEquals(1, count(results, Status.ENROLLED));
        assertEquals(31, count(results, Status.ALREADY_ENROLLED));
        assertEquals(List.of("A"), f.enrolled());
        assertEquals(List.of(), f.waitlist());
    }

    @RepeatedTest(REPEATS)
    void manyThreadsEnrollingTheSameLearnerOnAFullCourseCreateOneWaitlistEntry() throws Exception {
        Fixture f = new Fixture(1).eligible("A", "B");
        f.enroll("A");

        List<RegistrationResult> results = runTogether(32, i -> () -> f.service.enroll("B"));

        assertEquals(1, count(results, Status.WAITLISTED));
        assertEquals(31, count(results, Status.ALREADY_WAITLISTED));
        assertEquals(List.of("B"), f.waitlist());
        assertEquals(List.of("A"), f.enrolled());
    }

    // ------------------------------------------------------------------ drops

    @RepeatedTest(REPEATS)
    void manyThreadsDroppingTheSameLearnerFreeOneSeatAndPromoteExactlyOne() throws Exception {
        Fixture f = new Fixture(1).eligible("A", "B", "C");
        f.enrollAll("A", "B", "C");

        List<RegistrationResult> results = runTogether(32, i -> () -> f.service.drop("A"));

        assertEquals(1, count(results, Status.DROPPED));
        assertEquals(31, count(results, Status.NOT_REGISTERED));
        long promotions = results.stream().mapToInt(r -> r.promoted().size()).sum();
        assertEquals(1, promotions, "a repeated drop must never promote a second learner");
        assertEquals(List.of("B"), f.enrolled());
        assertEquals(List.of("C"), f.waitlist());
        Invariants.assertAll(f.service, f.directory);
    }

    @RepeatedTest(REPEATS)
    void concurrentDropsOfDifferentLearnersPromoteEachWaiterOnce() throws Exception {
        int seats = 8;
        Fixture f = new Fixture(seats);
        List<String> holders = new ArrayList<>();
        List<String> waiters = new ArrayList<>();
        for (int i = 0; i < seats; i++) {
            holders.add("H" + i);
            waiters.add("W" + i);
            f.eligible("H" + i, "W" + i);
        }
        holders.forEach(f::enroll);
        waiters.forEach(f::enroll);

        List<RegistrationResult> results = runTogether(seats, i -> () -> f.service.drop("H" + i));

        assertEquals(seats, count(results, Status.DROPPED));
        List<String> promoted = results.stream().flatMap(r -> r.promoted().stream()).toList();
        assertEquals(seats, promoted.size());
        assertEquals(new HashSet<>(waiters), new HashSet<>(promoted), "each waiter promoted exactly once");
        assertEquals(new HashSet<>(waiters), new HashSet<>(f.enrolled()));
        assertEquals(List.of(), f.waitlist());
        Invariants.assertAll(f.service, f.directory);
    }

    @RepeatedTest(REPEATS)
    void promotionHonoursQueueOrderWhenAWaiterIsIneligible() throws Exception {
        // D is ineligible and first in the queue; whichever concurrent drop promotes, E must get the seat.
        Fixture f = new Fixture(1).eligible("A", "E").ineligible("D");
        f.enrollAll("A", "D", "E");

        runTogether(16, i -> () -> f.service.drop("A"));

        assertEquals(List.of("E"), f.enrolled());
        assertEquals(List.of("D"), f.waitlist());
    }

    // ------------------------------------------------------------------ everything at once

    @RepeatedTest(10)
    void mixedStormOfEnrollsDropsAndEligibilityChangesKeepsEveryInvariant(RepetitionInfo repetition) throws Exception {
        int learners = 40;
        int workers = 8;
        int operationsPerWorker = 400;
        Fixture f = new Fixture(5);
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < learners; i++) {
            ids.add("L" + i);
            if (i % 2 == 0) {
                f.eligible("L" + i);
            } else {
                f.ineligible("L" + i);
            }
        }
        // Fixed per repetition so each worker's operation sequence can be reproduced (thread
        // interleaving still varies, which is the point of the test).
        long seed = 1000L * repetition.getCurrentRepetition();

        // Workers hammer enroll/drop/status; one extra thread makes ineligible learners eligible;
        // one observer checks the structural invariants on live snapshots while it all happens.
        List<Boolean> done = runTogether(workers + 2, t -> () -> {
            if (t < workers) {
                Random random = new Random(seed + t);
                for (int op = 0; op < operationsPerWorker; op++) {
                    String id = ids.get(random.nextInt(ids.size()));
                    switch (random.nextInt(3)) {
                        case 0 -> f.service.enroll(id);
                        case 1 -> f.service.drop(id);
                        default -> f.service.status(id);
                    }
                }
            } else if (t == workers) {
                for (int i = 1; i < learners; i += 2) {
                    f.directory.markCompleted("L" + i, Fixture.PREREQUISITE);
                    Thread.yield();
                }
            } else {
                for (int check = 0; check < 300; check++) {
                    Invariants.assertStructural(f.service, f.directory);
                }
            }
            return true;
        });

        assertEquals(workers + 2, done.size());
        f.service.processWaitlist(); // eligibility changed outside the service, so restore I5 explicitly
        Invariants.assertAll(f.service, f.directory);
        OfferingSnapshot snapshot = f.service.snapshot();
        Set<String> everyone = new HashSet<>(snapshot.enrolled());
        everyone.addAll(snapshot.waitlist());
        assertTrue(new HashSet<>(ids).containsAll(everyone), "only known learners can be registered");
        assertEquals(snapshot.enrolled().size() + snapshot.waitlist().size(), everyone.size(),
                "nobody is both enrolled and waitlisted, or listed twice");
    }

    @RepeatedTest(5)
    void directoryChangesWhileEnrollingNeverLeaveAnEligibleWaiterBehindAFreeSeat() throws Exception {
        // Seats are free and half the learners are ineligible; they become eligible mid-run.
        int learners = 20;
        Fixture f = new Fixture(learners);
        for (int i = 0; i < learners; i++) {
            f.ineligible("L" + i);
        }

        runTogether(learners * 2, t -> () -> {
            if (t < learners) {
                f.service.enroll("L" + t);
            } else {
                f.directory.markCompleted("L" + (t - learners), Fixture.PREREQUISITE);
            }
            return true;
        });

        f.service.processWaitlist();
        Invariants.assertAll(f.service, f.directory);
        // Everyone ends up eligible and there is a seat for each, so once processed all are enrolled.
        assertEquals(learners, f.enrolled().size());
        assertEquals(List.of(), f.waitlist());
    }
}
