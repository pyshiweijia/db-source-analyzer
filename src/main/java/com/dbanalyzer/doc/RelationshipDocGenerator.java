package com.dbanalyzer.doc;

import com.dbanalyzer.model.Relationship;
import com.dbanalyzer.model.TableMeta;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

import static com.dbanalyzer.doc.MarkdownWriter.*;

public class RelationshipDocGenerator {

    public void generate(Path output, List<String> schemas,
                         Map<String, TableMeta> tables,
                         List<Relationship> relationships) throws IOException {
        Files.createDirectories(output.getParent());

        // Group relationships
        List<Relationship> highConf = relationships.stream().filter(r -> "高".equals(r.getConfidence())).toList();
        List<Relationship> medConf = relationships.stream().filter(r -> "中".equals(r.getConfidence())).toList();
        List<Relationship> lowConf = relationships.stream().filter(r -> "低".equals(r.getConfidence())).toList();

        // Per-schema internal + cross-schema
        Map<String, List<Relationship>> internalBySchema = new LinkedHashMap<>();
        List<Relationship> crossSchema = new ArrayList<>();

        for (Relationship r : highConf) {
            if (r.getSource().getSchema().equalsIgnoreCase(r.getTarget().getSchema())) {
                internalBySchema.computeIfAbsent(r.getSource().getSchema(), k -> new ArrayList<>()).add(r);
            } else {
                crossSchema.add(r);
            }
        }

        try (BufferedWriter w = Files.newBufferedWriter(output, StandardCharsets.UTF_8)) {
            w.write("# 来源库关系说明\n\n");
            w.write("## 文档说明\n\n");
            w.write("- 关系说明基于字段值域命中分析识别隐式关联，不依赖物理外键约束。\n");
            w.write("- 置信度分为高/中/低三级，高置信度关系的来源覆盖率 ≥ 90%。\n");
            w.write("- 由于源库没有外键约束，这份文档以字段值命中关系为主，不以数据库物理约束为准。\n\n");

            w.write("## 总体概况\n\n");
            w.write("- 高置信关系：`" + highConf.size() + "` 条\n");
            w.write("- 中置信关系：`" + medConf.size() + "` 条\n");
            w.write("- 低置信关系：`" + lowConf.size() + "` 条\n");
            w.write("- 跨 Schema 关系：`" + crossSchema.size() + "` 条\n\n");

            // Per-schema high confidence
            for (String schema : schemas) {
                List<Relationship> internal = internalBySchema.getOrDefault(schema,
                        internalBySchema.getOrDefault(schema.toUpperCase(), List.of()));
                if (internal.isEmpty()) continue;
                w.write("## `" + schema + "` 内部高置信关系\n\n");
                writeRelTable(w, internal, 60);
            }

            // Cross-schema
            if (!crossSchema.isEmpty()) {
                w.write("## 跨 Schema 高置信关系\n\n");
                w.write("以下关系反映不同 Schema 之间的数据依赖：\n\n");
                writeRelTable(w, crossSchema, 40);
            }

            // Medium confidence
            if (!medConf.isEmpty()) {
                w.write("## 中置信关系（待业务确认）\n\n");
                writeRelTable(w, medConf, 40);
            }

            // Low confidence
            if (!lowConf.isEmpty()) {
                w.write("## 低置信关系（仅供参考）\n\n");
                writeRelTable(w, lowConf, 30);
            }

            w.write("## 使用建议\n\n");
            w.write("- 不要只依赖数据库物理外键，优先结合这份关系说明理解主链路。\n");
            w.write("- 对高置信但覆盖率未到 100% 的字段，迁移前要抽样核实未命中值。\n");
            w.write("- 对中低置信关系，需要结合业务语义进一步确认。\n");
        }
        System.out.println("[Stage 4] Generated 02_来源库关系说明.md");
    }

    private void writeRelTable(BufferedWriter w, List<Relationship> rels, int limit) throws IOException {
        w.write("| 来源字段 | 目标字段 | 来源覆盖率 | 目标覆盖率 | 依据 |\n");
        w.write("| --- | --- | ---: | ---: | --- |\n");
        int count = 0;
        for (Relationship r : rels) {
            if (count >= limit) break;
            w.write("| `" + r.getSource().getFullName() + "` | `" + r.getTarget().getFullName()
                    + "` | " + pct(r.getSourceCoverage()) + " | " + pct(r.getTargetCoverage())
                    + " | " + escape(r.getRationale()) + " |\n");
            count++;
        }
        w.write("\n");
    }
}
