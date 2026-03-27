package com.dbanalyzer.extract;

import com.dbanalyzer.util.CsvUtil;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public class MySqlMetadataExtractor implements MetadataExtractor {

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Override
    public void extractAll(Connection conn, List<String> schemas, Path outputDir) throws Exception {
        Files.createDirectories(outputDir);
        String inClause = schemas.stream().map(s -> "'" + s.replace("'", "''") + "'")
                .collect(Collectors.joining(","));

        exportSessionInfo(conn, outputDir, schemas);
        exportQuery(conn, outputDir, "tables.csv",
                "select table_schema, table_name, table_comment, engine, table_rows as stats_num_rows, "
                + "data_length, index_length, create_time, update_time, table_collation "
                + "from information_schema.tables where table_schema in (" + inClause + ") "
                + "and table_type = 'BASE TABLE' order by table_schema, table_name");
        exportQuery(conn, outputDir, "columns.csv",
                "select table_schema, table_name, ordinal_position, column_name, data_type, column_type, "
                + "is_nullable, column_default, character_maximum_length, numeric_precision, numeric_scale, "
                + "column_key, extra, column_comment "
                + "from information_schema.columns where table_schema in (" + inClause + ") "
                + "order by table_schema, table_name, ordinal_position");
        exportQuery(conn, outputDir, "constraints.csv",
                "select tc.constraint_schema, tc.table_schema, tc.table_name, tc.constraint_name, "
                + "tc.constraint_type, kcu.column_name, kcu.ordinal_position, "
                + "kcu.referenced_table_schema, kcu.referenced_table_name, kcu.referenced_column_name, "
                + "rc.update_rule, rc.delete_rule "
                + "from information_schema.table_constraints tc "
                + "left join information_schema.key_column_usage kcu "
                + "on tc.constraint_schema=kcu.constraint_schema and tc.table_schema=kcu.table_schema "
                + "and tc.table_name=kcu.table_name and tc.constraint_name=kcu.constraint_name "
                + "left join information_schema.referential_constraints rc "
                + "on tc.constraint_schema=rc.constraint_schema and tc.constraint_name=rc.constraint_name "
                + "and tc.table_name=rc.table_name "
                + "where tc.table_schema in (" + inClause + ") "
                + "order by tc.table_schema, tc.table_name, tc.constraint_name, kcu.ordinal_position");
        exportQuery(conn, outputDir, "indexes.csv",
                "select table_schema, table_name, index_name, non_unique, seq_in_index, column_name, "
                + "collation, cardinality, index_type, nullable "
                + "from information_schema.statistics where table_schema in (" + inClause + ") "
                + "order by table_schema, table_name, index_name, seq_in_index");
        exportRowCounts(conn, outputDir, schemas);
        System.out.println("[Stage 1] MySQL metadata extraction complete.");
    }

    private void exportSessionInfo(Connection conn, Path outputDir, List<String> schemas) throws Exception {
        Path output = outputDir.resolve("session_info.csv");
        try (BufferedWriter w = Files.newBufferedWriter(output, StandardCharsets.UTF_8)) {
            w.write("key,value"); w.newLine();
            CsvUtil.writeKeyValue(w, "schemas", String.join(",", schemas));
            CsvUtil.writeKeyValue(w, "analysis_time", LocalDateTime.now().format(TS));
            try (Statement stmt = conn.createStatement()) {
                try (ResultSet rs = stmt.executeQuery("select version()")) {
                    if (rs.next()) CsvUtil.writeKeyValue(w, "db_version", rs.getString(1));
                }
                try (ResultSet rs = stmt.executeQuery("select current_user()")) {
                    if (rs.next()) CsvUtil.writeKeyValue(w, "current_user", rs.getString(1));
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
                List<String> tableNames = new ArrayList<>();
                try (Statement stmt = conn.createStatement();
                     ResultSet rs = stmt.executeQuery(
                             "select table_name from information_schema.tables where table_schema = '"
                             + schema.replace("'", "''") + "' and table_type='BASE TABLE' order by table_name")) {
                    while (rs.next()) tableNames.add(rs.getString(1));
                }
                for (String table : tableNames) {
                    String countSql = "select count(*) from `" + schema.replace("`", "``") + "`.`"
                            + table.replace("`", "``") + "`";
                    try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(countSql)) {
                        if (rs.next()) {
                            w.write(CsvUtil.escape(schema) + "," + CsvUtil.escape(table) + ","
                                    + rs.getLong(1));
                            w.newLine();
                        }
                    } catch (SQLException ex) {
                        w.write(CsvUtil.escape(schema) + "," + CsvUtil.escape(table) + ",ERROR");
                        w.newLine();
                    }
                }
            }
        }
    }
}
