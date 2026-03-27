package com.dbanalyzer.model;

public class ColumnMeta {
    private final String schema;
    private final String table;
    private final int ordinal;
    private final String name;
    private final String dataType;
    private final String columnType;
    private final String nullable;
    private final String comment;
    private boolean primaryKey;
    private boolean uniqueKey;

    public ColumnMeta(String schema, String table, int ordinal, String name,
                      String dataType, String columnType, String nullable, String comment) {
        this.schema = schema;
        this.table = table;
        this.ordinal = ordinal;
        this.name = name;
        this.dataType = dataType;
        this.columnType = columnType;
        this.nullable = nullable;
        this.comment = comment;
    }

    public String getSchema() { return schema; }
    public String getTable() { return table; }
    public int getOrdinal() { return ordinal; }
    public String getName() { return name; }
    public String getDataType() { return dataType; }
    public String getColumnType() { return columnType; }
    public String getNullable() { return nullable; }
    public String getComment() { return comment; }
    public boolean isPrimaryKey() { return primaryKey; }
    public void setPrimaryKey(boolean pk) { this.primaryKey = pk; }
    public boolean isUniqueKey() { return uniqueKey; }
    public void setUniqueKey(boolean uq) { this.uniqueKey = uq; }

    public String getFullName() { return schema + "." + table + "." + name; }
    public String getTableFullName() { return schema + "." + table; }

    public String getUpperName() { return name.toUpperCase().replace("_", ""); }
}
