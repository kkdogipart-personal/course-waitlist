package com.example.waitlist;

/**
 * Identifier hygiene shared by the domain types: IDs are trimmed and must not be blank.
 * Matching is exact and case-sensitive after trimming (design assumption R1).
 */
final class Ids {

    private Ids() {
    }

    /**
     * @return the trimmed identifier, or {@code null} if {@code raw} is null or blank
     */
    static String normalise(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * @return the trimmed identifier
     * @throws IllegalArgumentException if {@code raw} is null or blank
     */
    static String require(String raw, String what) {
        String id = normalise(raw);
        if (id == null) {
            throw new IllegalArgumentException(what + " must not be null or blank");
        }
        return id;
    }
}
