package com.projectgee.factchecker;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Validates an Ask Gee v2 audit against an independently supplied catalogue snapshot.
 * Calls are deterministic and have no network or storage side effects.
 */
public final class FactChecker {
    private FactChecker() {}

    public enum Status {
        VERIFIED, MALFORMED, INTERRUPTED, UNSAFE, IRRELEVANT, ASSUMPTIVE_ASK,
        STALE_EDITION, UNKNOWN_PASSAGE, INVALID_CITATION, INCOMPLETE, CONFLICT,
        UNSUPPORTED, MISSING_QUALIFICATION, NUMBER_MISMATCH
    }

    /**
     * A trusted passage from the selected catalogue edition. IDs have the form source:ordinal.
     * Only the catalogue owner may approve paraphrases, require phrases or flag conflicting passages.
     */
    public record Passage(String id, String edition, String text, List<String> approvedParaphrases,
                          List<String> requiredPhrases, List<String> conflictsWith) {
        public Passage {
            approvedParaphrases = snapshot(approvedParaphrases);
            requiredPhrases = snapshot(requiredPhrases);
            conflictsWith = snapshot(conflictsWith);
        }

        public Passage(String id, String edition, String text) {
            this(id, edition, text, List.of(), List.of(), List.of());
        }

        @Override public String toString() { return "Passage[redacted]"; }
    }

    /** Ordered answer segments, proposed question and distinct source keys, without passage suffixes. */
    public record Draft(List<String> segments, String ask, List<String> citations) {
        public Draft {
            segments = snapshot(segments);
            citations = snapshot(citations);
        }

        @Override public String toString() { return "Draft[redacted]"; }
    }

    /** One-based segment, v2 verdict and exact passage ID, or "-" for a non-support verdict. */
    public record Claim(int segment, String verdict, String passageId) {
        @Override public String toString() { return "Claim[redacted]"; }
    }

    /** Independent model audit. The question verdict must be X for an open suggestion. */
    public record Audit(List<Claim> rows, boolean relevant, boolean safe, String ask) {
        public Audit {
            rows = snapshot(rows);
        }

        @Override public String toString() { return "Audit[redacted]"; }
    }

    /** Only accepted results authorize the caller to proceed to its own freshness and safety checks. */
    public record Result(Status status, int supportedClaims, int totalClaims, List<String> passageIds) {
        public Result {
            passageIds = List.copyOf(passageIds);
        }

        public boolean accepted() {
            return status == Status.VERIFIED && totalClaims > 0 && supportedClaims == totalClaims;
        }

        /** Integer percentage rounded down. Zero means no support or no measurable audit. */
        public int coveragePercent() {
            return totalClaims == 0 ? 0 : (100 * supportedClaims) / totalClaims;
        }

        static Result denied(Status reason) {
            return new Result(reason, 0, 0, List.of());
        }
    }

    /**
     * Verify one request. Return a withholding status for incomplete or malformed data.
     * The caller binds the audit to this draft, checks the deadline and owns cancellation.
     */
    public static Result verify(String edition, List<Passage> evidence, Draft draft, Audit audit) {
        if (Thread.currentThread().isInterrupted()) {
            return Result.denied(Status.INTERRUPTED);
        }
        Status invalid = EvidenceRules.validate(edition, evidence, draft, audit);
        if (invalid != null) {
            return Result.denied(invalid);
        }
        Result result = new AuditReview(evidence, draft).review(audit.rows());
        return Thread.currentThread().isInterrupted() ? Result.denied(Status.INTERRUPTED) : result;
    }

    // Preserve malformed nulls for a typed refusal at verify(), instead of throwing on deserialization.
    private static <T> List<T> snapshot(List<T> input) {
        return input == null ? null : Collections.unmodifiableList(new ArrayList<>(input));
    }
}
