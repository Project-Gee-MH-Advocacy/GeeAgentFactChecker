package com.projectgee.factchecker;

import com.projectgee.factchecker.FactChecker.Claim;
import com.projectgee.factchecker.FactChecker.Draft;
import com.projectgee.factchecker.FactChecker.Passage;
import com.projectgee.factchecker.FactChecker.Result;
import com.projectgee.factchecker.FactChecker.Status;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Per-request state. A fresh instance is used for every review. */
final class AuditReview {
    private final Map<String, Passage> passages = new HashMap<>();
    private final Set<String> conflicts = new HashSet<>();
    private final Set<String> usedSources = new HashSet<>();
    private final Set<String> proof = new TreeSet<>();
    private final Draft draft;

    AuditReview(List<Passage> evidence, Draft draft) {
        this.draft = draft;
        for (Passage item : evidence) {
            passages.put(item.id(), item);
            // Either side of a known disagreement can mark the conflict.
            if (!item.conflictsWith().isEmpty()) {
                conflicts.add(item.id());
                conflicts.addAll(item.conflictsWith());
            }
        }
    }

    Result review(List<Claim> rows) {
        Set<Claim> distinct = new HashSet<>();
        Set<Integer> factual = new HashSet<>();
        Set<Integer> neutral = new HashSet<>();
        int supported = 0;
        int total = 0;
        Status decision = Status.VERIFIED;
        for (Claim row : rows) {
            if (row == null || row.segment() < 1 || row.segment() > draft.segments().size()
                    || row.verdict() == null || row.passageId() == null || !distinct.add(row)) {
                return Result.denied(Status.MALFORMED);
            }
            String segment = draft.segments().get(row.segment() - 1);
            if ("X".equals(row.verdict())) {
                if (!"-".equals(row.passageId()) || !EvidenceRules.neutral(segment) || factual.contains(row.segment())) {
                    return Result.denied(Status.MALFORMED);
                }
                neutral.add(row.segment());
                continue;
            }
            if (neutral.contains(row.segment())) return Result.denied(Status.MALFORMED);
            factual.add(row.segment());
            Status status = assess(row, segment);
            if (status == Status.MALFORMED) return Result.denied(status);
            total++;
            if (status == Status.VERIFIED) {
                supported++;
            } else if (decision == Status.VERIFIED) {
                decision = status;
            }
        }
        if (total == 0 || factual.size() + neutral.size() != draft.segments().size()) {
            return Result.denied(Status.INCOMPLETE);
        }
        if (decision == Status.VERIFIED && !usedSources.equals(Set.copyOf(draft.citations()))) {
            return Result.denied(Status.INVALID_CITATION);
        }
        return new Result(decision, supported, total, List.copyOf(proof));
    }

    private Status assess(Claim row, String segment) {
        if ("S".equals(row.verdict())) return resolve(row.passageId(), segment);
        if (!"-".equals(row.passageId())) return Status.MALFORMED;
        return switch (row.verdict()) {
            case "C" -> Status.CONFLICT;
            case "U" -> Status.UNSUPPORTED;
            case "L" -> Status.MISSING_QUALIFICATION;
            case "D" -> Status.NUMBER_MISMATCH;
            default -> Status.MALFORMED;
        };
    }

    private Status resolve(String id, String segment) {
        if (!EvidenceRules.validId(id)) return Status.MALFORMED;
        Passage passage = passages.get(id);
        if (passage == null) return Status.UNKNOWN_PASSAGE;
        String source = id.substring(0, id.indexOf(':'));
        if (!draft.citations().contains(source)) return Status.INVALID_CITATION;
        if (conflicts.contains(id)) return Status.CONFLICT;
        Status result = EvidenceRules.support(segment, passage);
        if (result == Status.VERIFIED) {
            proof.add(id);
            usedSources.add(source);
        }
        return result;
    }
}
