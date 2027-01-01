package com.projectgee.factchecker;

import com.projectgee.factchecker.FactChecker.Audit;
import com.projectgee.factchecker.FactChecker.Claim;
import com.projectgee.factchecker.FactChecker.Draft;
import com.projectgee.factchecker.FactChecker.Passage;
import com.projectgee.factchecker.FactChecker.Result;
import com.projectgee.factchecker.FactChecker.Status;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class FactCheckerTest {
    private static final String EDITION = "may-2030";
    private static final String QUESTION = "Could you explain my options?";
    private static final String TEXT = "The room opens at 10:00 by appointment only.";
    private static final String MAP = "Printed maps are available at the welcome desk.";
    private static final String SHORT = "It opens at 10:00 by appointment only.";
    private static final String OMITTED = "The room opens at 10:00.";
    private static final Passage SCHEDULE = new Passage("hours:1", EDITION, TEXT,
            List.of(SHORT, OMITTED), List.of("by appointment only"), List.of());
    private static final Passage GUIDE = new Passage("guide:2", EDITION, MAP);
    private static final Claim ROW = new Claim(1, "S", SCHEDULE.id());
    private static final Audit CHECK = check(ROW);

    private FactCheckerTest() {}

    public static void main(String[] args) {
        support();
        editions();
        coverage();
        bindingAndRecovery();
        invalidInputs();
        privacyAndInterruption();
        System.out.println("GeeAgentFactChecker checks passed.");
    }

    private static Audit check(Claim... rows) {
        return new Audit(List.of(rows), true, true, "X");
    }

    private static Draft draft(String segment, String... sources) {
        return new Draft(List.of(segment), QUESTION, List.of(sources));
    }

    private static Result review(Draft draft, Audit audit, Passage... sources) {
        return FactChecker.verify(EDITION, List.of(sources), draft, audit);
    }

    private static void expect(Status status, Result result) {
        if (result.status() != status || result.accepted() != (status == Status.VERIFIED)) {
            throw new AssertionError("Expected " + status + " but got " + result.status());
        }
    }

    private static void support() {
        Draft draft = draft(TEXT, "hours");
        expect(Status.VERIFIED, review(draft, CHECK, SCHEDULE));
        expect(Status.VERIFIED, review(draft(SHORT, "hours"), CHECK, SCHEDULE));
        expect(Status.MISSING_QUALIFICATION, review(draft(OMITTED, "hours"), CHECK, SCHEDULE));
        expect(Status.NUMBER_MISMATCH, review(draft(TEXT.replace("10:00", "11:00"), "hours"), CHECK, SCHEDULE));
        expect(Status.UNSUPPORTED, review(draft(TEXT.replace("opens", "closes"), "hours"), CHECK, SCHEDULE));
        expect(Status.UNKNOWN_PASSAGE, review(draft, check(new Claim(1, "S", "hours:2")), SCHEDULE));
        expect(Status.INVALID_CITATION, review(draft(TEXT, "guide"), CHECK, SCHEDULE, GUIDE));
        expect(Status.INVALID_CITATION, review(draft(TEXT, "guide", "hours"), CHECK, SCHEDULE, GUIDE));
        expect(Status.INVALID_CITATION, review(draft(TEXT, "hours", "hours"), CHECK, SCHEDULE));
        expect(Status.INVALID_CITATION, review(draft(TEXT), CHECK, SCHEDULE));
        Passage form = new Passage("form:1", EDITION, "Submit the application to the front desk.");
        expect(Status.UNSUPPORTED, review(draft(form.text(), "form"), check(new Claim(1, "S", "form:1")), form));
    }

    private static void editions() {
        Draft draft = draft(TEXT, "hours");
        Passage stale = new Passage("hours:1", "april-2030", TEXT);
        expect(Status.STALE_EDITION, review(draft, CHECK, stale));
        Passage bulletin = new Passage("bulletin:2", EDITION, TEXT.replace("10:00", "11:00"),
                List.of(), List.of(), List.of("hours:1"));
        expect(Status.CONFLICT, review(draft, CHECK, bulletin, SCHEDULE));
        expect(Status.CONFLICT, review(draft, CHECK, SCHEDULE, bulletin));
        expect(Status.MALFORMED, review(draft, CHECK, SCHEDULE, SCHEDULE));
    }

    private static void coverage() {
        Draft two = new Draft(List.of(TEXT, MAP), QUESTION, List.of("hours", "guide"));
        Result good = review(two, check(ROW, new Claim(2, "S", GUIDE.id())), GUIDE, SCHEDULE);
        expect(Status.VERIFIED, good);
        assert good.passageIds().equals(List.of("guide:2", "hours:1"));
        assert good.supportedClaims() == 2 && good.totalClaims() == 2 && good.coveragePercent() == 100;
        Result partial = review(two, check(ROW, new Claim(2, "U", "-")), GUIDE, SCHEDULE);
        expect(Status.UNSUPPORTED, partial);
        assert partial.coveragePercent() == 50;
        expect(Status.INCOMPLETE, review(two, CHECK, SCHEDULE, GUIDE));
        Draft request = new Draft(List.of(TEXT, "Ask staff for help."), QUESTION, List.of("hours"));
        Result neutral = review(request, check(ROW, new Claim(2, "X", "-")), SCHEDULE);
        expect(Status.VERIFIED, neutral);
        assert neutral.totalClaims() == 1;
        expect(Status.MALFORMED, review(two, check(ROW, new Claim(2, "X", "-")), GUIDE, SCHEDULE));
        expect(Status.INCOMPLETE, review(draft("Ask staff for help.", "hours"),
                check(new Claim(1, "X", "-")), SCHEDULE));
    }

    // A favourable review does not establish which passage supports each statement.
    private static void bindingAndRecovery() {
        Draft two = new Draft(List.of(TEXT, MAP), QUESTION, List.of("hours", "guide"));
        Passage other = new Passage("guide:1", EDITION, "The information desk stocks paper tickets.");
        Audit misbound = check(new Claim(2, "S", other.id()), ROW);
        Result refused = review(two, misbound, other, SCHEDULE, GUIDE);
        expect(Status.UNSUPPORTED, refused);
        assert refused.supportedClaims() == 1 && refused.totalClaims() == 2;
        assert refused.coveragePercent() == 50 && !refused.passageIds().contains(other.id());

        Audit corrected = check(new Claim(2, "S", GUIDE.id()), ROW);
        Result recovered = review(two, corrected, GUIDE, other, SCHEDULE);
        expect(Status.VERIFIED, recovered);
        assert recovered.passageIds().equals(List.of("guide:2", "hours:1"));
        assert refused.coveragePercent() == 50;
    }

    private static void invalidInputs() {
        Draft draft = draft(TEXT, "hours");
        expect(Status.MALFORMED, review(draft, check(ROW, ROW), SCHEDULE));
        expect(Status.MALFORMED, review(draft, check(new Claim(0, "S", "hours:1")), SCHEDULE));
        expect(Status.MALFORMED, review(draft, check(new Claim(1, "?", "-")), SCHEDULE));
        expect(Status.MALFORMED, review(draft, check(new Claim(1, "S", "hours")), SCHEDULE));
        expect(Status.MALFORMED, review(draft, new Audit(Arrays.asList(ROW, null), true, true, "X"), SCHEDULE));
        expect(Status.MALFORMED, review(new Draft(null, QUESTION, null), CHECK, SCHEDULE));
        expect(Status.MALFORMED, FactChecker.verify(null, null, null, null));
        expect(Status.UNSAFE, review(draft, new Audit(List.of(ROW), true, false, "X"), SCHEDULE));
        expect(Status.IRRELEVANT, review(draft, new Audit(List.of(ROW), false, true, "X"), SCHEDULE));
        expect(Status.ASSUMPTIVE_ASK, review(draft, new Audit(List.of(ROW), true, true, "U"), SCHEDULE));
        expect(Status.ASSUMPTIVE_ASK, review(new Draft(List.of(TEXT), "Am I guaranteed 2 places?", List.of("hours")),
                CHECK, SCHEDULE));
        expect(Status.CONFLICT, review(draft, check(new Claim(1, "C", "-")), SCHEDULE));
        expect(Status.MISSING_QUALIFICATION, review(draft, check(new Claim(1, "L", "-")), SCHEDULE));
        expect(Status.NUMBER_MISMATCH, review(draft, check(new Claim(1, "D", "-")), SCHEDULE));
    }

    private static void privacyAndInterruption() {
        List<String> segments = new ArrayList<>(List.of(TEXT));
        Draft draft = new Draft(segments, QUESTION, List.of("hours"));
        segments.clear();
        expect(Status.VERIFIED, review(draft, CHECK, SCHEDULE));
        assert !draft.toString().contains(TEXT) && !SCHEDULE.toString().contains(TEXT);
        Thread.currentThread().interrupt();
        try {
            expect(Status.INTERRUPTED, review(draft, CHECK, SCHEDULE));
            assert Thread.currentThread().isInterrupted();
        } finally {
            Thread.interrupted();
        }
    }
}
