package fr.reviewbot.infrastructure.out.persistence;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Construit pas à pas une clause WHERE et la liste de ses paramètres, pour des recherches à critères facultatifs.
 * Seuls des fragments écrits dans le code sont ajoutés au SQL : les valeurs passent toujours par des « ? ».
 */
final class SqlFilter {

    private final StringBuilder sql = new StringBuilder(" WHERE 1=1");
    private final List<Object> params = new ArrayList<>();

    /** Ajoute {@code AND clause} avec ses paramètres. */
    SqlFilter and(String clause, Object... values) {
        sql.append(" AND ").append(clause);
        params.addAll(List.of(values));
        return this;
    }

    /** Ajoute {@code AND column IN (?, ?...)} ; sans effet si la liste est vide. */
    SqlFilter in(String column, Collection<String> values) {
        if (values.isEmpty()) {
            return this;
        }
        sql.append(" AND ").append(column).append(" IN (")
                .append("?,".repeat(values.size()), 0, values.size() * 2 - 1).append(')');
        params.addAll(values);
        return this;
    }

    String sql() {
        return sql.toString();
    }

    /** Renseigne les paramètres, puis ceux de {@code extra} (limite, décalage...). */
    JdbcExecutor.Binder binder(Object... extra) {
        List<Object> all = new ArrayList<>(params);
        all.addAll(List.of(extra));
        return statement -> {
            int index = 1;
            for (Object value : all) {
                statement.setObject(index++, value);
            }
        };
    }
}
