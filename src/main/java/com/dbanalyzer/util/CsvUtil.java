package com.dbanalyzer.util;

import com.dbanalyzer.model.ColumnMeta;
import com.dbanalyzer.model.ColumnProfile;
import com.dbanalyzer.model.TableMeta;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.*;
import java.util.regex.Pattern;

public class CsvUtil {

    public static void writeResultSet(ResultSet rs, Path output) throws SQLException, IOException {
        ResultSetMetaData meta = rs.getMetaData();
        int cols = meta.getColumnCount();
        try (BufferedWriter w = Files.newBufferedWriter(output, StandardCharsets.UTF_8)) {
            for (int i = 1; i <= cols; i++) {
                if (i > 1) w.write(',');
                w.write(escape(meta.getColumnLabel(i)));
            }
            w.newLine();
            while (rs.next()) {
                for (int i = 1; i <= cols; i++) {
                    if (i > 1) w.write(',');
                    w.write(escape(rs.getString(i)));
                }
                w.newLine();
            }
        }
    }

    public static void writeKeyValue(BufferedWriter w, String key, String value) throws IOException {
        w.write(escape(key));
        w.write(',');
        w.write(escape(value));
        w.newLine();
    }

    public static List<Map<String, String>> readCsv(Path path) throws IOException {
        List<Map<String, String>> rows = new ArrayList<>();
        try (BufferedReader r = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            String headerLine = r.readLine();
            if (headerLine == null) return rows;
            // strip BOM
            if (headerLine.startsWith("\uFEFF")) headerLine = headerLine.substring(1);
            String[] headers = parseCsvLine(headerLine);
            String line;
            while ((line = r.readLine()) != null) {
                String[] values = parseCsvLine(line);
                Map<String, String> row = new LinkedHashMap<>();
                for (int i = 0; i < headers.length; i++) {
                    row.put(headers[i].toLowerCase(), i < values.length ? values[i] : "");
                }
                rows.add(row);
            }
        }
        return rows;
    }

    public static Map<String, TableMeta> loadMetadata(Path metadataDir) throws IOException {
        Map<String, TableMeta> tables = new LinkedHashMap<>();

        for (Map<String, String> row : readCsv(metadataDir.resolve("tables.csv"))) {
            String schema = row.getOrDefault("table_schema", row.getOrDefault("owner", ""));
            String name = row.getOrDefault("table_name", "");
            String comment = clean(row.getOrDefault("table_comment", row.getOrDefault("comments", "")));
            String key = schema + "." + name;
            tables.put(key, new TableMeta(schema, name, comment));
        }

        Path rowCountsFile = metadataDir.resolve("table_row_counts.csv");
        if (Files.exists(rowCountsFile)) {
            for (Map<String, String> row : readCsv(rowCountsFile)) {
                String schema = row.getOrDefault("table_schema", row.getOrDefault("owner", ""));
                String name = row.getOrDefault("table_name", "");
                String countStr = row.getOrDefault("row_count", "");
                String key = schema + "." + name;
                TableMeta t = tables.get(key);
                if (t != null && countStr.matches("\\d+")) {
                    t.setRowCount(Long.parseLong(countStr));
                }
            }
        }

        for (Map<String, String> row : readCsv(metadataDir.resolve("columns.csv"))) {
            String schema = row.getOrDefault("table_schema", row.getOrDefault("owner", ""));
            String tableName = row.getOrDefault("table_name", "");
            String key = schema + "." + tableName;
            TableMeta table = tables.get(key);
            if (table == null) continue;

            String colName = row.getOrDefault("column_name", "");
            int ordinal = parseIntSafe(row.getOrDefault("ordinal_position", row.getOrDefault("column_id", "0")));
            String dataType = row.getOrDefault("data_type", "");
            String columnType = row.getOrDefault("column_type", dataType);
            String nullable = row.getOrDefault("is_nullable", row.getOrDefault("nullable", ""));
            String colComment = clean(row.getOrDefault("column_comment", row.getOrDefault("comments", "")));
            String columnKey = clean(row.getOrDefault("column_key", "")).toUpperCase();

            ColumnMeta col = new ColumnMeta(schema, tableName, ordinal, colName, dataType, columnType, nullable, colComment);
            if ("PRI".equals(columnKey) || "P".equals(columnKey)) col.setPrimaryKey(true);
            if ("UNI".equals(columnKey) || "U".equals(columnKey)) col.setUniqueKey(true);
            table.getColumns().add(col);
        }

        // Load constraints to mark PK/UQ for Oracle (where column_key is not in columns.csv)
        Path constraintsFile = metadataDir.resolve("constraints.csv");
        if (Files.exists(constraintsFile)) {
            for (Map<String, String> row : readCsv(constraintsFile)) {
                String schema = row.getOrDefault("table_schema", row.getOrDefault("owner", ""));
                String tableName = row.getOrDefault("table_name", "");
                String colName = row.getOrDefault("column_name", "");
                String cType = clean(row.getOrDefault("constraint_type", "")).toUpperCase();
                if (colName.isBlank()) continue;
                String key = schema + "." + tableName;
                TableMeta table = tables.get(key);
                if (table == null) continue;
                for (ColumnMeta col : table.getColumns()) {
                    if (col.getName().equalsIgnoreCase(colName)) {
                        if ("P".equals(cType) || "PRIMARY KEY".equals(cType)) col.setPrimaryKey(true);
                        if ("U".equals(cType) || "UNIQUE".equals(cType)) col.setUniqueKey(true);
                    }
                }
            }
        }

        return tables;
    }

    private static String[] parseCsvLine(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        sb.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    sb.append(c);
                }
            } else {
                if (c == '"') {
                    inQuotes = true;
                } else if (c == ',') {
                    fields.add(sb.toString());
                    sb.setLength(0);
                } else {
                    sb.append(c);
                }
            }
        }
        fields.add(sb.toString());
        return fields.toArray(new String[0]);
    }

    public static String escape(String value) {
        if (value == null) return "";
        boolean needsQuotes = value.contains(",") || value.contains("\"") || value.contains("\r") || value.contains("\n");
        String escaped = value.replace("\"", "\"\"");
        return needsQuotes ? "\"" + escaped + "\"" : escaped;
    }

    public static String clean(String value) {
        if (value == null) return "";
        return value.replace("\r", " ").replace("\n", " ").trim();
    }

    private static int parseIntSafe(String s) {
        try { return Integer.parseInt(s.trim()); } catch (Exception e) { return 0; }
    }
}
