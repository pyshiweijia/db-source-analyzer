package com.dbanalyzer.model;

import java.util.ArrayList;
import java.util.List;

public class TableMeta {
    private final String schema;
    private final String name;
    private final String comment;
    private long rowCount;
    private final List<ColumnMeta> columns = new ArrayList<>();

    public TableMeta(String schema, String name, String comment) {
        this.schema = schema;
        this.name = name;
        this.comment = comment;
    }

    public String getSchema() { return schema; }
    public String getName() { return name; }
    public String getComment() { return comment; }
    public long getRowCount() { return rowCount; }
    public void setRowCount(long rowCount) { this.rowCount = rowCount; }
    public List<ColumnMeta> getColumns() { return columns; }

    public String getFullName() { return schema + "." + name; }

    public List<String> getPkColumnNames() {
        return columns.stream().filter(ColumnMeta::isPrimaryKey).map(ColumnMeta::getName).toList();
    }

    public String getDomainPrefix() {
        int idx = name.indexOf('_');
        return idx > 0 ? name.substring(0, idx).toUpperCase() : "OTHER";
    }
}
