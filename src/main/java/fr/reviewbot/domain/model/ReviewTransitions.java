package fr.reviewbot.domain.model;

import java.time.Instant;

/**
     * Les changements d'état d'une revue. Une revue est un record immuable : chaque transition en fabrique une copie.
 */
public final class ReviewTransitions {

    private ReviewTransitions() {
    }

    /** Un worker commence la revue. */
    public static Review started(Review r, Instant now) {
        return copy(r, ModalEnum.ReviewStatus.RUNNING, r.verdict(), r.blockingCount(), r.majorCount(), r.minorCount(),
                Unset.TEXT, r.configSnapshot(), now, Unset.INSTANT);
    }

    /** La revue est terminée : on enregistre le décompte des problèmes et la configuration utilisée. */
//    public static Review finished(Review r, Instant now, String configSnapshot,
//                                  int blocking, int major, int minor) {
//        return copy(r, ModalEnum.ReviewStatus.DONE, r.verdict(), blocking, major, minor,
//                Unset.TEXT, configSnapshot, r.startedAt(), now);
//    }
    public static Review finished(Review r, Instant now, String configSnapshot,
                                  int blocking, int major, int minor) {
        return copy(r, ModalEnum.ReviewStatus.DONE, verdictFor(blocking, major), blocking, major, minor,
                Unset.TEXT, configSnapshot, r.startedAt(), now);
    }
    /** La revue a échoué définitivement. */
    public static Review failed(Review r, Instant now, String error) {
        return copy(r, ModalEnum.ReviewStatus.FAILED, r.verdict(), r.blockingCount(), r.majorCount(), r.minorCount(),
                error, r.configSnapshot(), r.startedAt(), now);
    }

    /** La tentative a échoué mais une autre est prévue : la revue retourne en attente. */
    public static Review requeued(Review r) {
        return copy(r, ModalEnum.ReviewStatus.QUEUED, r.verdict(), r.blockingCount(), r.majorCount(), r.minorCount(),
                Unset.TEXT, r.configSnapshot(), Unset.INSTANT, Unset.INSTANT);
    }

    /** La revue est abandonnée (dépôt désactivé entre-temps). */
    public static Review cancelled(Review r, Instant now) {
        return copy(r, ModalEnum.ReviewStatus.CANCELLED, r.verdict(), r.blockingCount(), r.majorCount(), r.minorCount(),
                r.errorMessage(), r.configSnapshot(), r.startedAt(), now);
    }

    /** Le verdict d'une revue terminée, d'après le nombre de problèmes bloquants et majeurs. */
    static ModalEnum.Verdict verdictFor(int blocking, int major) {
        if (blocking > 0) {
            return ModalEnum.Verdict.BLOCKING;
        }
        return major > 0 ? ModalEnum.Verdict.TO_FIX : ModalEnum.Verdict.APPROVED;
    }

    private static Review copy(Review r, ModalEnum.ReviewStatus status, ModalEnum.Verdict verdict, int blocking, int major, int minor,
                               String error, String configSnapshot, Instant startedAt, Instant finishedAt) {
        return new Review(r.id(), r.repositoryId(), r.prNumber(), r.prTitle(), r.prAuthor(), r.sourceBranch(),
                r.targetBranch(), r.headCommitSha(), status, verdict, blocking, major, minor,
                r.coverageChangedLines(), error, configSnapshot, r.globalCommentRef(),
                r.queuedAt(), startedAt, finishedAt);
    }
}
