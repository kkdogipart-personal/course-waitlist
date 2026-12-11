package com.example.waitlist;

import java.util.List;

/**
 * Test fixture: offering C-201 with prerequisite C-101, an in-memory directory, and a service.
 * Every {@code enroll}, {@code drop} and {@code processWaitlist} made through the fixture re-checks
 * the design invariants afterwards.
 *
 * <p>{@link #complete} deliberately does <em>not</em> check invariants: after a learner becomes
 * eligible, I5 is only restored by the next operation that runs the promotion pass.
 */
final class Fixture {

    static final String COURSE = "C-201";
    static final String PREREQUISITE = "C-101";

    final InMemoryLearnerDirectory directory = new InMemoryLearnerDirectory();
    final CourseOfferingService service;

    Fixture(int capacity) {
        this(Offering.of(COURSE, capacity, PREREQUISITE));
    }

    Fixture(Offering offering) {
        this.service = new CourseOfferingService(offering, directory);
    }

    /** Registers learners who have completed the prerequisite. */
    Fixture eligible(String... ids) {
        for (String id : ids) {
            directory.register(id, PREREQUISITE);
        }
        return this;
    }

    /** Registers learners who have completed nothing. */
    Fixture ineligible(String... ids) {
        for (String id : ids) {
            directory.register(id);
        }
        return this;
    }

    /** Simulates a learner completing the prerequisite. */
    void complete(String id) {
        directory.markCompleted(id, PREREQUISITE);
    }

    RegistrationResult enroll(String id) {
        RegistrationResult result = service.enroll(id);
        Invariants.assertAll(service, directory);
        return result;
    }

    RegistrationResult drop(String id) {
        RegistrationResult result = service.drop(id);
        Invariants.assertAll(service, directory);
        return result;
    }

    PromotionReport process() {
        PromotionReport report = service.processWaitlist();
        Invariants.assertAll(service, directory);
        return report;
    }

    RegistrationResult status(String id) {
        return service.status(id);
    }

    /** Enrolls each learner in order, asserting nothing about the results. */
    void enrollAll(String... ids) {
        for (String id : ids) {
            enroll(id);
        }
    }

    List<String> enrolled() {
        return service.snapshot().enrolled();
    }

    List<String> waitlist() {
        return service.snapshot().waitlist();
    }
}
