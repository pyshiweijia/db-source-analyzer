package com.dbanalyzer.dialect;

import com.dbanalyzer.model.ColumnMeta;

public class MySqlDialect implements SqlDialect {

    @Override
    public String quoteIdentifier(String name) {
        return "`" + name.replace("`", "``") + "`";
    }

    @Override
    public String quoteLiteral(String value) {
        return "'" + value.replace("'", "''") + "'";
    }

    @Override
    public String qualifiedTable(String schema, String table) {
        return quoteIdentifier(schema) + "." + quoteIdentifier(table);
    }

    @Override
    public String renderValueExpression(ColumnMeta column) {
        String col = quoteIdentifier(column.getName());
        if (isDateType(column.getDataType())) {
            return "date_format(" + col + ", '%Y-%m-%d %H:%i:%s')";
        }
        return "trim(cast(" + col + " as char))";
    }

    @Override
    public String minExpression(ColumnMeta column) {
        String col = quoteIdentifier(column.getName());
        if (isDateType(column.getDataType())) {
            return "date_format(min(" + col + "), '%Y-%m-%d %H:%i:%s')";
        }
        return "cast(min(" + col + ") as char)";
    }

    @Override
    public String maxExpression(ColumnMeta column) {
        String col = quoteIdentifier(column.getName());
        if (isDateType(column.getDataType())) {
            return "date_format(max(" + col + "), '%Y-%m-%d %H:%i:%s')";
        }
        return "cast(max(" + col + ") as char)";
    }

    @Override
    public String topNQuery(String innerSql, int limit) {
        return innerSql + " limit " + limit;
    }

    @Override
    public boolean isDateType(String dataType) {
        String upper = dataType.toUpperCase();
        return upper.contains("DATE") || upper.contains("TIME") || upper.contains("YEAR");
    }

    @Override
    public boolean isNumberType(String dataType) {
        String upper = dataType.toUpperCase();
        return upper.contains("INT") || upper.contains("DECIMAL") || upper.contains("NUMERIC")
                || upper.contains("FLOAT") || upper.contains("DOUBLE") || upper.contains("BIT");
    }

    @Override
    public boolean isStringType(String dataType) {
        String upper = dataType.toUpperCase();
        return upper.contains("CHAR") || upper.contains("TEXT") || upper.contains("BLOB")
                || upper.contains("BINARY") || upper.contains("ENUM") || upper.contains("SET");
    }

    @Override
    public boolean isLobType(String dataType) {
        String upper = dataType.toUpperCase();
        return upper.contains("BLOB") || upper.contains("TEXT")
                || upper.contains("BINARY") || upper.contains("JSON") || upper.contains("GEOMETRY");
    }
}
