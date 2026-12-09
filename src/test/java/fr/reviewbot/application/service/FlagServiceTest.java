package fr.reviewbot.application.service;

import fr.reviewbot.application.port.in.FlagFindings;
import fr.reviewbot.application.port.in.FlagResult;
import fr.reviewbot.application.port.out.FindingFlagStore;
import fr.reviewbot.application.port.out.FindingStore;
import fr.reviewbot.application.port.out.RepositoryStore;
import fr.reviewbot.application.port.out.ReviewStore;
import fr.reviewbot.domain.model.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class FlagServiceTest {

    @Autowired
    private FlagFindings flagging;

    @Autowired
    private FindingFlagStore flags;

    @Autowired
    private FindingStore findings;

    @Autowired
    private RepositoryStore repositories;

    @Autowired
    private ReviewStore reviews;

    private Finding savedFinding() throws Exception {
        var repo = repositories.save(Repository.create(ModalEnum.Platform.GITHUB, "acme/shop", "https://github.com/acme/shop.git",
                null, null));
        var review = reviews.save(Review.queued(repo.id(), "1", "t", "a", "s", "m", "sha"));
        return findings.save(new Finding(Unset.ID, review.id(), Unset.ID, Unset.ID, "PMD", "R", ModalEnum.Category.BUG,
                ModalEnum.Severity.MAJOR, "A.java", 1, 1, "t", "", "", true, "fp", null));
    }

    @Test
    void flagRecordsTheFlag() throws Exception {
        var finding = savedFinding();

        var result = flagging.flag(finding.id(), "alice", "voulu");

        var flagged = (FlagResult.Flagged) result;
        assertEquals("alice", flagged.flag().flaggedBy());
        assertEquals("voulu", flagged.flag().reason());
        assertTrue(flags.findByFindingId(finding.id()).isPresent());
    }

    @Test
    void flagOfUnknownFindingIsRefused() throws Exception {
        assertInstanceOf(FlagResult.FindingNotFound.class, flagging.flag(999_999L, "alice", "x"));
    }

    @Test
    void flaggingTwiceKeepsTheFirstFlag() throws Exception {
        var finding = savedFinding();
        flagging.flag(finding.id(), "alice", "a");

        var second = flagging.flag(finding.id(), "bob", "b");

        var already = (FlagResult.AlreadyFlagged) second;
        assertEquals("alice", already.existing().flaggedBy());
    }

    @Test
    void unflagRemovesTheFlagOnce() throws Exception {
        var finding = savedFinding();
        flagging.flag(finding.id(), "alice", "a");

        assertTrue(flagging.unflag(finding.id()));
        assertFalse(flagging.unflag(finding.id()));
        assertTrue(flags.findByFindingId(finding.id()).isEmpty());
    }
}
