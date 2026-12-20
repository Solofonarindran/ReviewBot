package fr.reviewbot.infrastructure.out.persistence;

import fr.reviewbot.application.port.out.ReviewSearch;
import fr.reviewbot.application.port.out.ReviewStore;
import fr.reviewbot.domain.model.ModalEnum;
import fr.reviewbot.domain.model.Review;
import fr.reviewbot.domain.model.ReviewFilter;
import fr.reviewbot.domain.model.Unset;
import org.springframework.stereotype.Component;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

@Component
public class JdbcReviewStore implements ReviewStore, ReviewSearch {
    private static final String COLUMNS = "id, repository_id, pr_number, pr_title, pr_author, source_branch, "
            + "target_branch, head_commit_sha, status, verdict, blocking_count, major_count, minor_count, "
            + "coverage_changed_lines, error_message, config_snapshot, global_comment_ref, "
            + "queued_at, started_at, finished_at";
    private static final String QUALIFIED_COLUMNS = "r." + COLUMNS.replace(", ", ", r.");
    private static final String FROM_REVIEWS = " FROM review r JOIN repository p ON p.id = r.repository_id";
    private static final String ORDER_NEWEST_FIRST = " ORDER BY queued_at DESC, id DESC";
    private final JdbcExecutor jdbc;
    private final Clock clock;

    public JdbcReviewStore(JdbcExecutor jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }
    @Override
    public Review save(Review r) {
        if (!Unset.isSaved(r.id())) {
            var queuedAt = Sql.toTimestamp(Unset.isSet(r.queuedAt()) ? r.queuedAt() : clock.instant());
            try {
                long id = jdbc.insert(
                        "INSERT INTO review (repository_id, pr_number, pr_title, pr_author, source_branch, "
                                + "target_branch, head_commit_sha, status, verdict, blocking_count, major_count, "
                                + "minor_count, coverage_changed_lines, error_message, config_snapshot, "
                                + "global_comment_ref, queued_at, started_at, finished_at) "
                                + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                        ps -> {
                            ps.setLong(1, r.repositoryId());
                            ps.setString(2, r.prNumber());
                            ps.setString(3, r.prTitle());
                            ps.setString(4, r.prAuthor());
                            ps.setString(5, r.sourceBranch());
                            ps.setString(6, r.targetBranch());
                            ps.setString(7, r.headCommitSha());
                            ps.setString(8, r.status().name());
                            ps.setString(9, Sql.name(r.verdict()));
                            ps.setInt(10, r.blockingCount());
                            ps.setInt(11, r.majorCount());
                            ps.setInt(12, r.minorCount());
                            ps.setBigDecimal(13, r.coverageChangedLines());
                            ps.setString(14, r.errorMessage());
                            ps.setString(15, r.configSnapshot());
                            ps.setString(16, r.globalCommentRef());
                            ps.setTimestamp(17, queuedAt);
                            ps.setTimestamp(18, Sql.toTimestamp(r.startedAt()));
                            ps.setTimestamp(19, Sql.toTimestamp(r.finishedAt()));
                        });
                return findById(id).orElseThrow();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }

        try {
            int rows = jdbc.update(
                    "UPDATE review SET pr_title=?, pr_author=?, source_branch=?, target_branch=?, head_commit_sha=?, "
                            + "status=?, verdict=?, blocking_count=?, major_count=?, minor_count=?, "
                            + "coverage_changed_lines=?, error_message=?, config_snapshot=?, global_comment_ref=?, "
                            + "started_at=?, finished_at=? WHERE id=?",
                    ps -> {
                        ps.setString(1, r.prTitle());
                        ps.setString(2, r.prAuthor());
                        ps.setString(3, r.sourceBranch());
                        ps.setString(4, r.targetBranch());
                        ps.setString(5, r.headCommitSha());
                        ps.setString(6, r.status().name());
                        ps.setString(7, Sql.name(r.verdict()));
                        ps.setInt(8, r.blockingCount());
                        ps.setInt(9, r.majorCount());
                        ps.setInt(10, r.minorCount());
                        ps.setBigDecimal(11, r.coverageChangedLines());
                        ps.setString(12, r.errorMessage());
                        ps.setString(13, r.configSnapshot());
                        ps.setString(14, r.globalCommentRef());
                        ps.setTimestamp(15, Sql.toTimestamp(r.startedAt()));
                        ps.setTimestamp(16, Sql.toTimestamp(r.finishedAt()));
                        ps.setLong(17, r.id());
                    });
            if (rows == 0) {
                throw new RuntimeException("Revue introuvable : " + r.id(), null);
            }
            return findById(r.id()).orElseThrow();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public Optional<Review> findById(long id) {
        try {
            return jdbc.queryOne("SELECT " + COLUMNS + " FROM review WHERE id = ?",
                    ps -> ps.setLong(1, id), JdbcReviewStore::map);
        }catch(Exception e){
            throw new RuntimeException(e);
        }

    }

    @Override
    public List<Review> findByRepositoryId(long repositoryId) {
        try {
            return jdbc.query("SELECT " + COLUMNS + " FROM review WHERE repository_id = ?" + ORDER_NEWEST_FIRST,
                    ps -> ps.setLong(1, repositoryId), JdbcReviewStore::map);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public List<Review> findPage(int limit, int offset) {
        try {
            return jdbc.query("SELECT " + COLUMNS + " FROM review" + ORDER_NEWEST_FIRST + " LIMIT ? OFFSET ?",
                    ps -> {
                        ps.setInt(1, limit);
                        ps.setInt(2, offset);
                    }, JdbcReviewStore::map);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }

    }

    @Override
    public long count() {
        try {
            return jdbc.queryOne("SELECT COUNT(*) FROM review", ps -> { }, rs -> rs.getLong(1)).orElse(0L);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public List<Review> search(ReviewFilter filter, int limit, int offset) throws SQLException {
        return jdbc.query("SELECT " + QUALIFIED_COLUMNS + FROM_REVIEWS + where(filter).sql()
                        + " ORDER BY r.queued_at DESC, r.id DESC LIMIT ? OFFSET ?",
                where(filter).binder(limit, offset), JdbcReviewStore::map);
    }

    @Override
    public long count(ReviewFilter filter) throws SQLException {
        return jdbc.queryOne("SELECT COUNT(*)" + FROM_REVIEWS + where(filter).sql(),
                where(filter).binder(), rs -> rs.getLong(1)).orElse(0L);
    }

    private SqlFilter where(ReviewFilter filter) {
        var where = new SqlFilter();
        if (Unset.isSaved(filter.repositoryId())) {
            where.and("r.repository_id = ?", filter.repositoryId());
        }
        where.in("p.platform", filter.platforms().stream().map(Enum::name).toList());
        where.in("r.verdict", filter.verdicts().stream().map(Enum::name).toList());
        where.in("r.status", filter.statuses().stream().map(Enum::name).toList());
        if (filter.days() > 0) {
            where.and("r.queued_at >= ?", Sql.toTimestamp(clock.instant().minus(filter.days(), ChronoUnit.DAYS)));
        }
        if (!filter.text().isEmpty()) {
            where.and("LOWER(r.pr_title) LIKE ? ESCAPE '\\'", "%" + escapeLike(filter.text().toLowerCase()) + "%");
        }
        return where;
    }

    /** Neutralise % et _ pour que le texte cherché soit pris à la lettre. */
    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static Review map(ResultSet rs) throws SQLException {
        return new Review(
                rs.getLong("id"),
                rs.getLong("repository_id"),
                rs.getString("pr_number"),
                rs.getString("pr_title"),
                rs.getString("pr_author"),
                rs.getString("source_branch"),
                rs.getString("target_branch"),
                rs.getString("head_commit_sha"),
                Sql.getEnum(rs, "status", ModalEnum.ReviewStatus.class),
                Sql.getEnum(rs, "verdict", ModalEnum.Verdict.class),
                rs.getInt("blocking_count"),
                rs.getInt("major_count"),
                rs.getInt("minor_count"),
                rs.getBigDecimal("coverage_changed_lines"),
                rs.getString("error_message"),
                rs.getString("config_snapshot"),
                rs.getString("global_comment_ref"),
                Sql.getInstant(rs, "queued_at"),
                Sql.getInstant(rs, "started_at"),
                Sql.getInstant(rs, "finished_at"));
    }

}
