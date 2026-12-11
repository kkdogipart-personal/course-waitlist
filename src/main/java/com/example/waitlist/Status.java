package com.example.waitlist;

/**
 * Outcome of a registration request. Request-level problems are reported with these values,
 * never with exceptions, and never change state.
 */
public enum Status {

    /** Holds a seat. Also returned when the call itself promoted the learner from the waitlist. */
    ENROLLED,

    /** Newly added to the waitlist. */
    WAITLISTED,

    /** Duplicate enroll request; the learner already holds a seat. Nothing changed. */
    ALREADY_ENROLLED,

    /** Duplicate enroll request; the learner is already waitlisted. No second record is created. */
    ALREADY_WAITLISTED,

    /** The learner is not in the learner directory. Nothing changed. */
    UNKNOWN_LEARNER,

    /** The learner ID was null or blank. Nothing changed. */
    INVALID_REQUEST,

    /** An enrolled learner dropped; the seat was released and the promotion pass ran. */
    DROPPED,

    /** A waitlisted learner left the queue. */
    LEFT_WAITLIST,

    /** The learner is neither enrolled nor waitlisted (repeated or never-registered drop). Nothing changed. */
    NOT_REGISTERED
}
