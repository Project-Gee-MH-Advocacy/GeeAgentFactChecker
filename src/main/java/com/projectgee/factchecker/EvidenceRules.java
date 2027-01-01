package com.projectgee.factchecker;

import com.projectgee.factchecker.FactChecker.Audit;
import com.projectgee.factchecker.FactChecker.Draft;
import com.projectgee.factchecker.FactChecker.Passage;
import com.projectgee.factchecker.FactChecker.Status;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** Structural and deterministic checks that a favourable model verdict cannot override. */
final class EvidenceRules {
    private static final int MAX_ROWS = 12;
    private static final String SOURCE = "[A-Za-z0-9_-]{1,64}";
    private static final Pattern ID = Pattern.compile(SOURCE + ":[1-9][0-9]{0,5}");
    private static final Pattern NUMBER = Pattern.compile("\\p{N}+(?:[.,:]\\p{N}+)*");
    private static final Pattern UNSAFE_TEXT = Pattern.compile(
            "[\\p{Cc}\\p{Cf}<>@/{}*#`]|https?:|www\\.|\\b(stop taking|skip your|your diagnosis|you must refuse)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern PRESUMPTION = Pattern.compile(
            "\\b(must|entitled|guarantee|always|never|cannot|since|because)\\b|\\p{N}", Pattern.CASE_INSENSITIVE);
    private static final Pattern FORM_INSTRUCTION = Pattern.compile(
            "\\b(director|submit|deliver|must send)\\b", Pattern.CASE_INSENSITIVE);

    private EvidenceRules() {}

    static Status validate(String edition, List<Passage> evidence, Draft draft, Audit audit) {
        if (!text(edition, 100) || draft == null || audit == null || !bounded(evidence, 256)
                || !bounded(draft.segments(), MAX_ROWS) || !bounded(audit.rows(), MAX_ROWS)
                || !text(draft.ask(), 195) || !text(audit.ask(), 1)) {
            return Status.MALFORMED;
        }
        if (!audit.safe()) return Status.UNSAFE;
        if (!audit.relevant()) return Status.IRRELEVANT;
        if (!audit.ask().equals("X") || !draft.ask().endsWith("?")
                || PRESUMPTION.matcher(draft.ask()).find() || UNSAFE_TEXT.matcher(draft.ask()).find()) {
            return Status.ASSUMPTIVE_ASK;
        }
        int length = draft.segments().size() - 1;
        for (String segment : draft.segments()) {
            if (!text(segment, 580)) return Status.MALFORMED;
            if (UNSAFE_TEXT.matcher(segment).find()) return Status.UNSAFE;
            length += segment.length();
        }
        if (length > 580) return Status.MALFORMED;
        if (!bounded(draft.citations(), 3)
                || draft.citations().stream().anyMatch(id -> id == null || !id.matches(SOURCE) || id.equals("-"))
                || new HashSet<>(draft.citations()).size() != draft.citations().size()) {
            return Status.INVALID_CITATION;
        }
        Set<String> ids = new HashSet<>();
        for (Passage passage : evidence) {
            if (passage == null || !validId(passage.id()) || !ids.add(passage.id())
                    || !text(passage.text(), 720) || !phrases(passage.approvedParaphrases())
                    || !phrases(passage.requiredPhrases()) || passage.conflictsWith() == null
                    || passage.conflictsWith().size() > 256
                    || !passage.conflictsWith().stream().allMatch(EvidenceRules::validId)) {
                return Status.MALFORMED;
            }
            if (!edition.equals(passage.edition())) return Status.STALE_EDITION;
        }
        return null;
    }

    private static boolean phrases(List<String> values) {
        return values != null && values.size() <= 32 && values.stream().allMatch(s -> text(s, 720));
    }

    private static boolean bounded(List<?> values, int limit) {
        return values != null && !values.isEmpty() && values.size() <= limit;
    }

    private static boolean text(String value, int limit) {
        return value != null && value.length() <= limit && !value.isBlank();
    }

    static boolean validId(String id) {
        return id != null && ID.matcher(id).matches();
    }

    static boolean neutral(String segment) {
        return segment.matches("^(Ask|Check|Talk|Speak|Contact|Find out) .+")
                && !PRESUMPTION.matcher(segment).find();
    }

    static Status support(String segment, Passage passage) {
        String sourceText = passage.text();
        if (sourceText.strip().split("\\s+").length < 4) return Status.UNSUPPORTED;
        if (passage.id().startsWith("form:") && FORM_INSTRUCTION.matcher(segment).find()) {
            return Status.UNSUPPORTED;
        }
        if (!numbers(sourceText).containsAll(numbers(segment))) return Status.NUMBER_MISMATCH;
        if (!passage.requiredPhrases().stream().allMatch(segment::contains)) return Status.MISSING_QUALIFICATION;
        // A model cannot certify an arbitrary paraphrase simply by returning an existing passage ID.
        if (!sourceText.equals(segment) && !passage.approvedParaphrases().contains(segment)) {
            return Status.UNSUPPORTED;
        }
        return Status.VERIFIED;
    }

    private static List<String> numbers(String phrase) {
        return NUMBER.matcher(phrase).results().map(match -> match.group()).toList();
    }
}
