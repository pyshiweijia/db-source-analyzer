package com.dbanalyzer.extract;

import com.dbanalyzer.util.CsvUtil;

import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public class OracleMetadataExtractor implements MetadataExtractor {

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Override
    public void extractAll(Connection conn, List<String> schemas, Path outputDir) throws Exception {
        Files.createDirectories(outputDir);
        String inClause = schemas.stream()
                .map(s -> "'" + s.replace("'", "''").toUpperCase() + "'")
                .collect(Collectors.joining(","));

        exportSessionInfo(conn, outputDir, schemas);

        exportQuery(conn, outputDir, "tables.csv",
                "select t.owner as table_schema, t.table_name, "
                + "tc.comments as table_comment, t.tablespace_name, "
                + "t.num_rows as stats_num_rows, t.last_analyzed "
                + "from all_tables t "
                + "left join all_tab_comments tc on t.owner = tc.owner and t.table_name = tc.table_name "
                + "where t.owner in (" + inClause + ") order by t.owner, t.table_name");

        exportQuery(conn, outputDir, "columns.csv",
                "select c.owner as table_schema, c.table_name, c.column_id as ordinal_position, "
                + "c.column_name, c.data_type, "
                + "c.data_type || case when c.data_precision is not null then '(' || c.data_precision || "
                + "case when c.data_scale is not null and c.data_scale > 0 then ',' || c.data_scale else '' end || ')' "
                + "when c.char_length > 0 then '(' || c.char_length || ')' else '' end as column_type, "
                + "c.nullable as is_nullable, c.data_default as column_default, "
                + "cc.comments as column_comment "
                + "from all_tab_columns c "
                + "left join all_col_comments cc on c.owner = cc.owner "
                + "and c.table_name = cc.table_name and c.column_name = cc.column_name "
                + "where c.owner in (" + inClause + ") order by c.owner, c.table_name, c.column_id");

        exportQuery(conn, outputDir, "constraints.csv",
                "select uc.owner as table_schema, uc.table_name, uc.constraint_name, "
                + "uc.constraint_type, ucc.column_name, ucc.position, "
                + "uc.status, uc.r_constraint_name, uc.delete_rule "
                + "from all_constraints uc "
                + "left join all_cons_columns ucc on uc.owner = ucc.owner "
                + "and uc.constraint_name = ucc.constraint_name "
                + "where uc.owner in (" + inClause + ") "
                + "and uc.constraint_type in ('P','U','R') "
                + "order by uc.owner, uc.table_name, uc.constraint_name, ucc.position");

        exportQuery(conn, outputDir, "indexes.csv",
                "select ui.owner as table_schema, ui.table_name, ui.index_name, ui.uniqueness, "
                + "ui.index_type, uic.column_position, uic.column_name "
                + "from all_indexes ui "
                + "left join all_ind_columns uic on ui.owner = uic.index_owner "
                + "and ui.index_name = uic.index_name and ui.table_name = uic.table_name "
                + "where ui.owner in (" + inClause + ") "
                + "order by ui.owner, ui.table_name, ui.index_name, uic.column_position");

        exportRowCounts(conn, outputDir, schemas);
        System.out.println("[Stage 1] Oracle metadata extraction complete.");
    }

    private void exportSessionInfo(Connection conn, Path outputDir, List<String> schemas) throws Exception {
        Path output = outputDir.resolve("session_info.csv");
        try (BufferedWriter w = Files.newBufferedWriter(output, StandardCharsets.UTF_8)) {
            w.write("key,value"); w.newLine();
            CsvUtil.writeKeyValue(w, "schemas", String.join(",", schemas));
            CsvUtil.writeKeyValue(w, "analysis_time", LocalDateTime.now().format(TS));
            try (Statement stmt = conn.createStatement()) {
                try (ResultSet rs = stmt.executeQuery("select user from dual")) {
                    if (rs.next()) CsvUtil.writeKeyValue(w, "session_user", rs.getString(1));
                }
                try (ResultSet rs = stmt.executeQuery(
                        "select sys_context('USERENV','DB_NAME') from dual")) {
                    if (rs.next()) CsvUtil.writeKeyValue(w, "db_name", rs.getString(1));
                }
            }
        }
    }

    private void exportQuery(Connection conn, Path outputDir, String fileName, String sql) throws Exception {
        Path output = outputDir.resolve(fileName);
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            CsvUtil.writeResultSet(rs, output);
        }
    }

    private void exportRowCounts(Connection conn, Path outputDir, List<String> schemas) throws Exception {
        Path output = outputDir.resolve("table_row_counts.csv");
        try (BufferedWriter w = Files.newBufferedWriter(output, StandardCharsets.UTF_8)) {
            w.write("table_schema,table_name,row_count"); w.newLine();
            for (String schema : schemas) {
                String upperSchema = schema.toUpperCase();
                List<String> tableNames = new ArrayList<>();
                try (Statement stmt = conn.createStatement();
                     ResultSet rs = stmt.executeQuery(
                             "select table_name from all_tables where owner = '"
                             + upperSchema.replace("'", "''") + "' order by table_name")) {
                    while (rs.next()) tableNames.add(rs.getString(1));
                }
                for (String table : tableNames) {
                    String q = "\"" + upperSchema.replace("\"", "\"\"") + "\".\""
                            + table.replace("\"", "\"\"") + "\"";
                    try (Statement stmt = conn.createStatement()) {
                        stmt.setQueryTimeout(60);
                        try (ResultSet rs = stmt.executeQuery("select count(*) from " + q)) {
                            if (rs.next()) {
                                w.write(CsvUtil.escape(upperSchema) + "," + CsvUtil.escape(table) + ","
                                        + rs.getLong(1));
                                w.newLine();
                            }
                        }
                    } catch (SQLException ex) {
                        w.write(CsvUtil.escape(upperSchema) + "," + CsvUtil.escape(table) + ",ERROR");
                        w.newLine();
                    }
                }
            }
        }
    }
}
