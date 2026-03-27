package com.dbanalyzer.dialect;

import com.dbanalyzer.model.ColumnMeta;

public class OracleDialect implements SqlDialect {

    @Override
    public String quoteIdentifier(String name) {
        return "\"" + name.replace("\"", "\"\"") + "\"";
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
            return "to_char(" + col + ", 'YYYY-MM-DD HH24:MI:SS')";
        }
        if (isNumberType(column.getDataType())) {
            return "trim(to_char(" + col + "))";
        }
        return "trim(" + col + ")";
    }

    @Override
    public String minExpression(ColumnMeta column) {
        String col = quoteIdentifier(column.getName());
        if (isDateType(column.getDataType())) {
            return "to_char(min(" + col + "), 'YYYY-MM-DD HH24:MI:SS')";
        }
        return "trim(to_char(min(" + col + ")))";
    }

    @Override
    public String maxExpression(ColumnMeta column) {
        String col = quoteIdentifier(column.getName());
        if (isDateType(column.getDataType())) {
            return "to_char(max(" + col + "), 'YYYY-MM-DD HH24:MI:SS')";
        }
        return "trim(to_char(max(" + col + ")))";
    }

    @Override
    public String topNQuery(String innerSql, int limit) {
        return "select * from (" + innerSql + ") where rownum <= " + limit;
    }

    @Override
    public boolean isDateType(String dataType) {
        String upper = dataType.toUpperCase();
        return upper.contains("DATE") || upper.contains("TIMESTAMP");
    }

    @Override
    public boolean isNumberType(String dataType) {
        String upper = dataType.toUpperCase();
        return upper.contains("NUMBER") || upper.contains("INTEGER") || upper.contains("FLOAT")
                || upper.contains("DECIMAL") || upper.contains("NUMERIC");
    }

    @Override
    public boolean isStringType(String dataType) {
        String upper = dataType.toUpperCase();
        return upper.contains("CHAR") || upper.contains("CLOB") || upper.contains("LONG");
    }

    @Override
    public boolean isLobType(String dataType) {
        String upper = dataType.toUpperCase();
        return upper.contains("BLOB") || upper.contains("CLOB") || upper.contains("LONG")
                || upper.contains("RAW") || upper.contains("BFILE") || upper.contains("XMLTYPE");
    }
}
