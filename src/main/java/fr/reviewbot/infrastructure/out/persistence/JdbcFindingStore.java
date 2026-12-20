package fr.reviewbot.infrastructure.out.persistence;

import fr.reviewbot.application.port.out.FindingSearch;
import fr.reviewbot.application.port.out.FindingStore;
import fr.reviewbot.domain.model.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.util.*;

/** Adaptateur JDBC du port FindingStore (table finding). */
@Component
public class JdbcFindingStore implements FindingStore, FindingSearch {

    private static final String COLUMNS = "id, review_id, analysis_run_id, merged_into_id, source, rule_id, "
            + "category, severity, file_path, line_start, line_end, title, message, suggestion, in_diff, "
            + "fingerprint, created_at";

    private static final String QUALIFIED_COLUMNS = "f." + COLUMNS.replace(", ", ", f.");

    private static final String FROM_FINDINGS = " FROM finding f JOIN review r ON r.id = f.review_id "
            + "LEFT JOIN finding_flag fl ON fl.finding_id = f.id";

    private static final String MOST_SEVERE_FIRST = " ORDER BY CASE f.severity WHEN 'BLOCKING' THEN 0 "
            + "WHEN 'MAJOR' THEN 1 WHEN 'MINOR' THEN 2 ELSE 3 END, f.file_path, f.line_start, f.id";

    private final JdbcExecutor jdbc;
    private final Clock clock;

    public JdbcFindingStore(JdbcExecutor jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    public Finding save(Finding f) throws SQLException {
        if (!Unset.isSaved(f.id())) {
            var createdAt = Sql.toTimestamp(Unset.isSet(f.createdAt()) ? f.createdAt() : clock.instant());
            long id = jdbc.insert(
                    "INSERT INTO finding (review_id, analysis_run_id, merged_into_id, source, rule_id, category, "
                            + "severity, file_path, line_start, line_end, title, message, suggestion, in_diff, "
                            + "fingerprint, created_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                    ps -> {
                        ps.setLong(1, f.reviewId());
                        Sql.setId(ps, 2, f.analysisRunId());
                        Sql.setId(ps, 3, f.mergedIntoId());
                        ps.setString(4, f.source());
                        ps.setString(5, f.ruleId());
                        ps.setString(6, f.category().name());
                        ps.setString(7, f.severity().name());
                        ps.setString(8, f.filePath());
                        Sql.setNumber(ps, 9, f.lineStart());
                        Sql.setNumber(ps, 10, f.lineEnd());
                        ps.setString(11, f.title());
                        ps.setString(12, f.message());
                        ps.setString(13, f.suggestion());
                        ps.setBoolean(14, f.inDiff());
                        ps.setString(15, f.fingerprint());
                        ps.setTimestamp(16, createdAt);
                    });
            return findById(id).orElseThrow();
        }
        int rows = jdbc.update(
                "UPDATE finding SET analysis_run_id=?, merged_into_id=?, source=?, rule_id=?, category=?, "
                        + "severity=?, file_path=?, line_start=?, line_end=?, title=?, message=?, suggestion=?, "
                        + "in_diff=?, fingerprint=? WHERE id=?",
                ps -> {
                    Sql.setId(ps, 1, f.analysisRunId());
                    Sql.setId(ps, 2, f.mergedIntoId());
                    ps.setString(3, f.source());
                    ps.setString(4, f.ruleId());
                    ps.setString(5, f.category().name());
                    ps.setString(6, f.severity().name());
                    ps.setString(7, f.filePath());
                    Sql.setNumber(ps, 8, f.lineStart());
                    Sql.setNumber(ps, 9, f.lineEnd());
                    ps.setString(10, f.title());
                    ps.setString(11, f.message());
                    ps.setString(12, f.suggestion());
                    ps.setBoolean(13, f.inDiff());
                    ps.setString(14, f.fingerprint());
                    ps.setLong(15, f.id());
                });
        if (rows == 0) {
            throw new RuntimeException("Problème introuvable : " + f.id(), null);
        }
        return findById(f.id()).orElseThrow();
    }

    @Override
    @Transactional
    public List<Finding> saveAll(List<Finding> findings) throws SQLException {
        List<Finding> saved = new ArrayList<>(findings.size());
        for (Finding finding : findings) {
            saved.add(save(finding));
        }
        return saved;
    }

    @Override
    public Optional<Finding> findById(long id) throws SQLException {
        return jdbc.queryOne("SELECT " + COLUMNS + " FROM finding WHERE id = ?",
                ps -> ps.setLong(1, id), JdbcFindingStore::map);
    }

    @Override
    public List<Finding> findByReviewId(long reviewId) throws SQLException {
        return jdbc.query("SELECT " + COLUMNS + " FROM finding WHERE review_id = ? ORDER BY id",
                ps -> ps.setLong(1, reviewId), JdbcFindingStore::map);
    }

    @Override
    public List<Finding> search(FindingFilter filter) throws SQLException {
        return searchViews(filter, Integer.MAX_VALUE, 0).stream().map(FindingView::finding).toList();
    }

    @Override
    public List<FindingView> searchViews(FindingFilter filter, int limit, int offset) throws SQLException {
        return jdbc.query("SELECT " + QUALIFIED_COLUMNS + ", fl.id AS flag_id, fl.flagged_by, fl.reason, "
                        + "fl.flagged_at" + FROM_FINDINGS + where(filter).sql() + MOST_SEVERE_FIRST
                        + " LIMIT ? OFFSET ?",
                where(filter).binder(limit, offset), JdbcFindingStore::mapView);
    }

    @Override
    public long count(FindingFilter filter) throws SQLException {
        return jdbc.queryOne("SELECT COUNT(*)" + FROM_FINDINGS + where(filter).sql(),
                where(filter).binder(), rs -> rs.getLong(1)).orElse(0L);
    }

    @Override
    public List<SourceStat> countBySource() throws SQLException {
        return jdbc.query("SELECT f.source, COUNT(*) AS total, COUNT(fl.id) AS flagged "
                        + "FROM finding f LEFT JOIN finding_flag fl ON fl.finding_id = f.id "
                        + "WHERE f.merged_into_id IS NULL GROUP BY f.source ORDER BY f.source",
                ps -> { },
                rs -> new SourceStat(rs.getString("source"), rs.getLong("total"), rs.getLong("flagged")));
    }

    private static SqlFilter where(FindingFilter filter) {
        var where = new SqlFilter();
        if (Unset.isSaved(filter.reviewId())) {
            where.and("f.review_id = ?", filter.reviewId());
        }
        if (Unset.isSaved(filter.repositoryId())) {
            where.and("r.repository_id = ?", filter.repositoryId());
        }
        where.in("f.category", filter.categories().stream().map(Enum::name).toList());
        where.in("f.severity", filter.severities().stream().map(Enum::name).toList());
        where.in("f.source", filter.sources());
        switch (filter.flagging()) {
            case FLAGGED -> where.and("fl.id IS NOT NULL");
            case UNFLAGGED -> where.and("fl.id IS NULL");
            case ANY -> { }
        }
        if (filter.inDiffOnly()) {
            where.and("f.in_diff = TRUE");
        }
        if (!filter.includeMerged()) {
            where.and("f.merged_into_id IS NULL");
        }
        return where;
    }

    @Override
    public List<Finding> findByReviewIdAndFingerprint(long reviewId, String fingerprint) throws SQLException {
        return jdbc.query("SELECT " + COLUMNS + " FROM finding WHERE review_id = ? AND fingerprint = ? ORDER BY id",
                ps -> {
                    ps.setLong(1, reviewId);
                    ps.setString(2, fingerprint);
                }, JdbcFindingStore::map);
    }

    @Override
    public Map<ModalEnum.Severity, Long> countVisibleBySeverity(long reviewId) throws SQLException {
        Map<ModalEnum.Severity, Long> counts = new EnumMap<>(ModalEnum.Severity.class);
        for (ModalEnum.Severity severity : ModalEnum.Severity.values()) {
            counts.put(severity, 0L);
        }
        jdbc.query("SELECT severity, COUNT(*) AS total FROM finding "
                        + "WHERE review_id = ? AND merged_into_id IS NULL GROUP BY severity",
                ps -> ps.setLong(1, reviewId),
                rs -> {
                    counts.put(ModalEnum.Severity.valueOf(rs.getString("severity")), rs.getLong("total"));
                    return rs.getLong("total");
                });
        return counts;
    }

    private static Finding map(ResultSet rs) throws SQLException {
        return new Finding(
                rs.getLong("id"),
                rs.getLong("review_id"),
                Sql.getId(rs, "analysis_run_id"),
                Sql.getId(rs, "merged_into_id"),
                rs.getString("source"),
                rs.getString("rule_id"),
                Sql.getEnum(rs, "category", ModalEnum.Category.class),
                Sql.getEnum(rs, "severity", ModalEnum.Severity.class),
                rs.getString("file_path"),
                Sql.getNumber(rs, "line_start"),
                Sql.getNumber(rs, "line_end"),
                rs.getString("title"),
                rs.getString("message"),
                rs.getString("suggestion"),
                rs.getBoolean("in_diff"),
                rs.getString("fingerprint"),
                Sql.getInstant(rs, "created_at"));
    }

    private static FindingView mapView(ResultSet rs) throws SQLException {
        Finding finding = map(rs);
        rs.getLong("flag_id");
        if (rs.wasNull()) {
            return FindingView.unflagged(finding);
        }
        return new FindingView(finding, true, rs.getString("flagged_by"), rs.getString("reason"),
                Sql.getInstant(rs, "flagged_at"));
    }
}


