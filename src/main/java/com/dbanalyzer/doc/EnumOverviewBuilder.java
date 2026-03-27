package com.dbanalyzer.doc;

import com.dbanalyzer.model.ColumnMeta;
import com.dbanalyzer.model.ColumnProfile;
import com.dbanalyzer.model.TableMeta;
import com.dbanalyzer.profile.ProfileFilter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

public class EnumOverviewBuilder {

    public record EnumEntry(TableMeta table, ColumnMeta column, ColumnProfile profile) {}

    public static List<EnumEntry> build(Map<String, TableMeta> tables,
                                        Map<String, ColumnProfile> profiles) {
        List<EnumEntry> entries = new ArrayList<>();
        List<TableMeta> sortedTables = tables.values().stream()
                .sorted(Comparator.comparing(TableMeta::getSchema).thenComparing(TableMeta::getName))
                .toList();

        for (TableMeta table : sortedTables) {
            if (table.getRowCount() <= 0) continue;
            for (ColumnMeta col : table.getColumns()) {
                // Key fix: exclude PK, UQ, and identifier-like fields
                if (col.isPrimaryKey()) continue;
                if (col.isUniqueKey()) continue;
                if (ProfileFilter.looksLikeIdentifier(col)) continue;

                ColumnProfile p = profiles.get(col.getFullName());
                if (p == null || p.getTopValues().isEmpty()) continue;
                if (p.getDistinctCount() > 20) continue;

                entries.add(new EnumEntry(table, col, p));
            }
        }
        return entries;
    }
}
