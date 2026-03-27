package com.dbanalyzer.profile;

import com.dbanalyzer.dialect.SqlDialect;
import com.dbanalyzer.model.ColumnMeta;
import com.dbanalyzer.model.ColumnProfile;
import com.dbanalyzer.model.ColumnProfile.ValueCount;
import com.dbanalyzer.model.TableMeta;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class ColumnProfiler {

    private static final int LOW_CARDINALITY_THRESHOLD = 12;
    private static final int TOP_VALUE_LIMIT = 8;
    private static final int SAMPLE_VALUE_LIMIT = 5;

    private final SqlDialect dialect;

    public ColumnProfiler(SqlDialect dialect) {
        this.dialect = dialect;
    }

    public ColumnProfile profile(Connection conn, TableMeta table, ColumnMeta column) throws SQLException {
        ColumnProfile p = new ColumnProfile();
        String qt = dialect.qualifiedTable(table.getSchema(), table.getName());
        String qc = dialect.quoteIdentifier(column.getName());

        boolean lob = dialect.isLobType(column.getDataType());

        if (lob) {
            // LOB fields: only null rate (count non-null), skip distinct/topN/min/max
            String countSql = "select count(" + qc + ") from " + qt;
            try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(countSql)) {
                if (rs.next()) {
                    p.setNonNullCount(rs.getLong(1));
                }
            }
            return p;
        }

        String expr = dialect.renderValueExpression(column);

        // Count and distinct
        String countSql = "select count(" + qc + "), count(distinct " + qc + ") from " + qt;
        try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(countSql)) {
            if (rs.next()) {
                p.setNonNullCount(rs.getLong(1));
                p.setDistinctCount(rs.getLong(2));
            }
        }

        if (p.getNonNullCount() == 0) return p;

        // Min/Max for date and number types
        if (dialect.isDateType(column.getDataType()) || dialect.isNumberType(column.getDataType())) {
            String rangeSql = "select " + dialect.minExpression(column) + ", "
                    + dialect.maxExpression(column) + " from " + qt + " where " + qc + " is not null";
            try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(rangeSql)) {
                if (rs.next()) {
                    p.setMinValue(clean(rs.getString(1)));
                    p.setMaxValue(clean(rs.getString(2)));
                }
            }
        }

        // Top values or sample values
        if (p.getDistinctCount() <= LOW_CARDINALITY_THRESHOLD || ProfileFilter.looksLikeStatus(column)) {
            p.setTopValues(queryTopValues(conn, qt, qc, expr, TOP_VALUE_LIMIT));
        } else {
            p.setSampleValues(querySampleValues(conn, qt, qc, expr, SAMPLE_VALUE_LIMIT));
        }

        return p;
    }

    public void profileAll(Connection conn, Map<String, TableMeta> tables,
                           Map<String, ColumnProfile> profiles) throws SQLException {
        List<ColumnMeta> toProfile = new ArrayList<>();
        for (TableMeta table : tables.values()) {
            if (table.getRowCount() <= 0) continue;
            for (ColumnMeta col : table.getColumns()) {
                if (ProfileFilter.shouldProfile(col)) toProfile.add(col);
            }
        }

        int total = toProfile.size();
        for (int i = 0; i < total; i++) {
            ColumnMeta col = toProfile.get(i);
            TableMeta table = tables.get(col.getTableFullName());
            if (table == null || table.getRowCount() <= 0) continue;
            profiles.put(col.getFullName(), profile(conn, table, col));
            if ((i + 1) % 50 == 0) {
                System.out.printf("[Stage 2] Profiled %d/%d columns%n", i + 1, total);
            }
        }
        System.out.printf("[Stage 2] Column profiling complete. %d columns profiled.%n", total);
    }

    private List<ValueCount> queryTopValues(Connection conn, String qt, String qc,
                                            String expr, int limit) throws SQLException {
        List<ValueCount> result = new ArrayList<>();
        String innerSql = "select " + expr + " as v, count(*) as c from " + qt
                + " where " + qc + " is not null group by " + expr + " order by count(*) desc, " + expr;
        String sql = dialect.topNQuery(innerSql, limit);
        try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                result.add(new ValueCount(clean(rs.getString(1)), rs.getLong(2)));
            }
        }
        return result;
    }

    private List<String> querySampleValues(Connection conn, String qt, String qc,
                                           String expr, int limit) throws SQLException {
        List<String> result = new ArrayList<>();
        String innerSql = "select distinct " + expr + " as v from " + qt
                + " where " + qc + " is not null order by " + expr;
        String sql = dialect.topNQuery(innerSql, limit);
        try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                String v = clean(rs.getString(1));
                if (!v.isEmpty()) result.add(v);
            }
        }
        return result;
    }

    private static String clean(String v) {
        return v == null ? "" : v.replace("\r", " ").replace("\n", " ").trim();
    }
}
