package com.dbanalyzer.doc;

import com.dbanalyzer.comment.CommentResolver;
import com.dbanalyzer.model.*;
import com.dbanalyzer.profile.ProfileFilter;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

import static com.dbanalyzer.doc.MarkdownWriter.*;

public class StructureDocGenerator {

    private final CommentResolver commentResolver = new CommentResolver();

    public void generate(Path output, List<String> schemas,
                         Map<String, TableMeta> tables,
                         Map<String, ColumnProfile> profiles) throws IOException {
        Files.createDirectories(output.getParent());
        List<TableMeta> sorted = tables.values().stream()
                .sorted(Comparator.comparing(TableMeta::getSchema).thenComparing(TableMeta::getName))
                .toList();

        try (BufferedWriter w = Files.newBufferedWriter(output, StandardCharsets.UTF_8)) {
            w.write("# 来源库结构说明\n\n");
            w.write("## 文档说明\n\n");
            w.write("- 面向业务研发人员，用于说明来源库中有什么库、有什么表、每张表有什么字段。\n");
            w.write("- 本次覆盖 Schema：" + schemas.stream().map(s -> "`" + s + "`").collect(Collectors.joining("、")) + "。\n");
            w.write("- 空表保留结构说明，非空表后续会进入关系与质量分析。\n");
            w.write("- 注释中 `[原生]` 表示来自数据库自带注释，`[推断]` 表示基于表名/字段名模式推断，需业务确认。\n\n");

            // Schema overview
            w.write("## 分库概览\n\n");
            w.write("| Schema | 表数 | 非空表数 | 总行数 |\n| --- | ---: | ---: | ---: |\n");
            for (String schema : schemas) {
                List<TableMeta> schemaTables = sorted.stream().filter(t -> t.getSchema().equalsIgnoreCase(schema)).toList();
                long nonEmpty = schemaTables.stream().filter(t -> t.getRowCount() > 0).count();
                long totalRows = schemaTables.stream().mapToLong(TableMeta::getRowCount).sum();
                w.write("| `" + schema + "` | " + schemaTables.size() + " | " + nonEmpty + " | " + totalRows + " |\n");
            }

            // Full table catalog
            w.write("\n## 全量表清单\n\n");
            w.write("| 表名 | 注释 | 行数 | 主键 | 分组 |\n| --- | --- | ---: | --- | --- |\n");
            for (TableMeta t : sorted) {
                TaggedComment tc = commentResolver.resolveTable(t);
                w.write("| `" + t.getFullName() + "` | " + escape(tc.display()) + " | " + t.getRowCount()
                        + " | `" + String.join(",", t.getPkColumnNames()) + "` | `" + t.getDomainPrefix() + "` |\n");
            }

            // Enum / low-cardinality overview
            List<EnumOverviewBuilder.EnumEntry> enumEntries = EnumOverviewBuilder.build(tables, profiles);
            if (!enumEntries.isEmpty()) {
                w.write("\n## 低基数字段概览\n\n");
                w.write("> 仅列出非主键、非唯一键、非标识类字段中去重值 ≤ 20 的低基数字段。\n\n");
                w.write("| 字段 | 注释 | 非空率 | 去重值 | 值分布 |\n| --- | --- | ---: | ---: | --- |\n");
                for (var entry : enumEntries) {
                    TaggedComment cc = commentResolver.resolveColumn(entry.column());
                    double nonNullRate = (double) entry.profile().getNonNullCount()
                            / Math.max(entry.table().getRowCount(), 1);
                    w.write("| `" + entry.column().getFullName() + "` | " + escape(cc.display())
                            + " | " + pct(nonNullRate) + " | " + entry.profile().getDistinctCount()
                            + " | " + escape(formatTopValues(entry.profile().getTopValues())) + " |\n");
                }
            }

            // Per-schema detail
            for (String schema : schemas) {
                w.write("\n## `" + schema + "` 表结构明细\n\n");
                List<TableMeta> schemaTables = sorted.stream()
                        .filter(t -> t.getSchema().equalsIgnoreCase(schema)).toList();
                for (TableMeta t : schemaTables) {
                    TaggedComment tc = commentResolver.resolveTable(t);
                    w.write("### `" + t.getFullName() + "`\n\n");
                    w.write("- 注释：" + tc.display() + "\n");
                    w.write("- 行数：`" + t.getRowCount() + "`\n");
                    w.write("- 主键：`" + String.join(",", t.getPkColumnNames()) + "`\n\n");
                    w.write("| 序号 | 字段名 | 注释 | 类型 | 可空 | 键类型 | 业务语义画像 | 数据画像 |\n");
                    w.write("| ---: | --- | --- | --- | --- | --- | --- | --- |\n");
                    for (ColumnMeta c : t.getColumns().stream().sorted(Comparator.comparingInt(ColumnMeta::getOrdinal)).toList()) {
                        TaggedComment cc = commentResolver.resolveColumn(c);
                        String keyType = c.isPrimaryKey() ? "PK" : (c.isUniqueKey() ? "UQ" : "");
                        ColumnProfile p = profiles.get(c.getFullName());
                        String semantics = inferSemantics(c, p);
                        String dataProfile = buildDataProfile(t, p);
                        w.write("| " + c.getOrdinal() + " | `" + c.getName() + "` | "
                                + escape(cc.display()) + " | " + escape(c.getColumnType()) + " | "
                                + (isNullable(c) ? "是" : "否") + " | " + keyType + " | "
                                + escape(semantics) + " | " + escape(dataProfile) + " |\n");
                    }
                    w.write("\n");
                }
            }
        }
        System.out.println("[Stage 4] Generated 01_来源库结构说明.md");
    }

    private boolean isNullable(ColumnMeta c) {
        String n = c.getNullable().toUpperCase();
        return "YES".equals(n) || "Y".equals(n);
    }

    private String inferSemantics(ColumnMeta column, ColumnProfile profile) {
        List<String> parts = new ArrayList<>();
        String upper = column.getUpperName();

        if (column.isPrimaryKey()) parts.add("主键标识字段");
        else if (column.isUniqueKey()) parts.add("唯一标识字段");

        if (upper.endsWith("ID") && !column.isPrimaryKey()) parts.add("关联ID字段");
        else if (upper.endsWith("NO") || upper.endsWith("BH") || upper.endsWith("HM") || upper.endsWith("ZH")) parts.add("编号/号码字段");
        else if (upper.endsWith("CODE") || upper.endsWith("DM")) parts.add("代码字段");
        else if (upper.endsWith("BSM")) parts.add("内部对象标识字段");
        else if (upper.endsWith("YWH")) parts.add("业务号字段");
        else if (upper.endsWith("BDCDYH")) parts.add("不动产单元号");

        if (ProfileFilter.looksLikeStatus(column)) parts.add("状态/类型/标记字段");
        if (ProfileFilter.looksLikeName(column)) parts.add("名称描述字段");
        if (column.getDataType() != null && column.getDataType().toUpperCase().matches(".*?(DATE|TIME|TIMESTAMP).*")) {
            parts.add("时间字段");
        }

        if (profile != null && profile.getNonNullCount() > 0) {
            if (profile.getDistinctCount() <= 1) {
                parts.add("当前数据接近单值");
            } else if (!profile.getTopValues().isEmpty() && profile.getDistinctCount() <= 12
                    && !column.isPrimaryKey() && !column.isUniqueKey()
                    && !ProfileFilter.looksLikeIdentifier(column)) {
                parts.add("低基数字段");
            } else if (ProfileFilter.looksLikeIdentifier(column)
                    && profile.getDistinctCount() >= Math.max(5, (long) (profile.getNonNullCount() * 0.8))) {
                parts.add("高离散标识字段");
            }
        }

        return parts.isEmpty() ? "待业务确认" : String.join("；", parts);
    }

    private String buildDataProfile(TableMeta table, ColumnProfile profile) {
        if (profile == null) {
            return table.getRowCount() == 0 ? "空表未画像" : "";
        }
        List<String> parts = new ArrayList<>();
        parts.add("非空率 " + pct((double) profile.getNonNullCount() / Math.max(table.getRowCount(), 1)));
        parts.add("去重值 " + profile.getDistinctCount());
        if (profile.getMinValue() != null && !profile.getMinValue().isEmpty()) {
            parts.add("范围 " + profile.getMinValue() + " ~ " + (profile.getMaxValue() != null ? profile.getMaxValue() : "-"));
        }
        if (!profile.getTopValues().isEmpty()) {
            parts.add("分布 " + formatTopValues(profile.getTopValues()));
        } else if (!profile.getSampleValues().isEmpty()) {
            parts.add("样本 " + String.join(" / ", profile.getSampleValues()));
        }
        return String.join("；", parts);
    }
}
