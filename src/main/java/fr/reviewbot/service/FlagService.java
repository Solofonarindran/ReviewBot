package fr.reviewbot.service;

import fr.reviewbot.application.port.in.FlagFindings;
import fr.reviewbot.application.port.in.FlagResult;
import fr.reviewbot.application.port.out.FindingFlagStore;
import fr.reviewbot.application.port.out.FindingStore;
import fr.reviewbot.domain.model.FindingFlag;

import java.util.Objects;

/** Signalement des faux positifs. */
public final class FlagService implements FlagFindings {

    private final FindingStore findings;
    private final FindingFlagStore flags;

    public FlagService(FindingStore findings, FindingFlagStore flags) {
        this.findings = Objects.requireNonNull(findings, "findings");
        this.flags = Objects.requireNonNull(flags, "flags");
    }

    @Override
    public FlagResult flag(long findingId, String flaggedBy, String reason) throws Exception {
        if (findings.findById(findingId).isEmpty()) {
            return new FlagResult.FindingNotFound();
        }
        var existing = flags.findByFindingId(findingId);
        if (existing.isPresent()) {
            return new FlagResult.AlreadyFlagged(existing.get());
        }
        return new FlagResult.Flagged(flags.save(FindingFlag.of(findingId, flaggedBy, reason)));
    }

    @Override
    public boolean unflag(long findingId) throws Exception {
        if (flags.findByFindingId(findingId).isEmpty()) {
            return false;
        }
        flags.deleteByFindingId(findingId);
        return true;
    }
}
