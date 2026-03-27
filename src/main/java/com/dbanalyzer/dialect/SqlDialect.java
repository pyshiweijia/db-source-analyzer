package com.dbanalyzer.dialect;

import com.dbanalyzer.model.ColumnMeta;

public interface SqlDialect {
    String quoteIdentifier(String name);
    String quoteLiteral(String value);
    String qualifiedTable(String schema, String table);
    String renderValueExpression(ColumnMeta column);
    String minExpression(ColumnMeta column);
    String maxExpression(ColumnMeta column);
    String topNQuery(String innerSql, int limit);
    boolean isDateType(String dataType);
    boolean isNumberType(String dataType);
    boolean isStringType(String dataType);
    boolean isLobType(String dataType);
}
