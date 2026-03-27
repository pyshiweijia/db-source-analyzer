package com.dbanalyzer.doc;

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

public class QualityDocGenerator {

    public void generate(Path output, List<String> schemas,
                         Map<String, TableMeta> tables,
                         Map<String, ColumnProfile> profiles,
                         List<Relationship> relationships) throws IOException {
        Files.createDirectories(output.getParent());

        List<TableMeta> allTables = new ArrayList<>(tables.values());
        List<TableMeta> noCommentTables = allTables.stream()
                .filter(t -> t.getComment() == null || t.getComment().isBlank()).toList();
        List<TableMeta> emptyTables = allTables.stream()
                .filter(t -> t.getRowCount() == 0).toList();
        long noCommentColumns = allTables.stream().flatMap(t -> t.getColumns().stream())
                .filter(c -> c.getComment() == null || c.getComment().isBlank()).count();
        List<Relationship> incompleteHigh = relationships.stream()
                .filter(r -> "高".equals(r.getConfidence()) && r.getSourceCoverage() < 1.0).toList();

        // Degraded fields: status/identifier columns with distinct <= 1 in non-empty tables
        List<DegradedField> degraded = new ArrayList<>();
        for (TableMeta t : allTables) {
            if (t.getRowCount() <= 0) continue;
            for (ColumnMeta c : t.getColumns()) {
                ColumnProfile p = profiles.get(c.getFullName());
                if (p == null) continue;
                if ((ProfileFilter.looksLikeStatus(c) || ProfileFilter.looksLikeIdentifier(c))
                        && p.getNonNullCount() > 0 && p.getDistinctCount() <= 1) {
                    degraded.add(new DegradedField(t, c, p));
                }
            }
        }
        degraded.sort(Comparator.comparingLong((DegradedField d) -> d.table.getRowCount()).reversed());

        try (BufferedWriter w = Files.newBufferedWriter(output, StandardCharsets.UTF_8)) {
            w.write("# 来源库数据质量分析\n\n");
            w.write("## 总体判断\n\n");
            w.write("- 来源库最大的问题不是主键缺失，而是缺注释、缩写命名、无外键、空表多。\n");
            w.write("- 全库 `" + allTables.size() + "` 张表中，空表 `" + emptyTables.size() + "` 张。\n");
            w.write("- 无表注释表 `" + noCommentTables.size() + "` 张；无字段注释字段 `" + noCommentColumns + "` 个。\n");
            w.write("- 这意味着后续迁移必须依赖值域核实和业务确认，不能按表名字面含义直接映射。\n\n");

            w.write("## 主要问题\n\n");
            w.write("| 编号 | 问题类型 | 对象 | 现象 | 影响 |\n| --- | --- | --- | --- | --- |\n");
            w.write("| DQ-001 | 元数据缺失 | 全库 | `" + noCommentTables.size()
                    + "` 张表无表注释，`" + noCommentColumns + "` 个字段无注释。 | 业务语义无法仅靠元数据确认。 |\n");
            w.write("| DQ-002 | 空表比例高 | 全库 | `" + emptyTables.size()
                    + "` 张表当前无数据。 | 迁移范围需区分历史预留表和当前有效表。 |\n");

            int idx = 3;
            for (Relationship rel : incompleteHigh.stream().limit(8).toList()) {
                w.write("| DQ-" + String.format("%03d", idx) + " | 关系不完整 | `"
                        + rel.getSource().getFullName() + "` | 命中 `" + rel.getOverlap() + "/"
                        + rel.getSourceDistinct() + "`，疑似存在孤儿值。 | 迁移时不能把该字段当成绝对外键。 |\n");
                idx++;
            }
            for (DegradedField d : degraded.stream().limit(8).toList()) {
                w.write("| DQ-" + String.format("%03d", idx) + " | 字段退化 | `"
                        + d.column.getFullName() + "` | 非空率 `"
                        + pct((double) d.profile.getNonNullCount() / Math.max(d.table.getRowCount(), 1))
                        + "`，去重值仅 `" + d.profile.getDistinctCount()
                        + "`。 | 字段可能已退化为固定常量，建模价值存疑。 |\n");
                idx++;
            }

            // Large table priority
            w.write("\n## 大表优先核实建议\n\n");
            w.write("| 表名 | 行数 | 注释 |\n| --- | ---: | --- |\n");
            allTables.stream()
                    .sorted(Comparator.comparingLong(TableMeta::getRowCount).reversed())
                    .limit(15)
                    .forEach(t -> {
                        try {
                            w.write("| `" + t.getFullName() + "` | " + t.getRowCount()
                                    + " | " + escape(t.getComment() != null ? t.getComment() : "") + " |\n");
                        } catch (IOException e) { throw new RuntimeException(e); }
                    });

            w.write("\n## 建议后续动作\n\n");
            w.write("1. 优先核实行数最大的核心表的真实业务定位。\n");
            w.write("2. 对所有高置信关系中覆盖率 < 100% 的字段做样本抽查，确认是否存在一对多或历史残值。\n");
            w.write("3. 明确各 Schema 中哪些表需要随业务库一起迁移，哪些只需映射。\n");
            w.write("4. 对空表做保留/废弃/历史预留分类，避免把无效对象带入迁移范围。\n");
            w.write("5. 对退化字段（去重值 ≤ 1）确认是否仍有建模意义。\n");
        }
        System.out.println("[Stage 4] Generated 03_来源库数据质量分析.md");
    }

    private record DegradedField(TableMeta table, ColumnMeta column, ColumnProfile profile) {}
}
