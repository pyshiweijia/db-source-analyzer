package com.dbanalyzer.relation;

import com.dbanalyzer.dialect.SqlDialect;
import com.dbanalyzer.model.ColumnMeta;
import com.dbanalyzer.model.ColumnProfile;
import com.dbanalyzer.model.Relationship;
import com.dbanalyzer.model.TableMeta;
import com.dbanalyzer.profile.ProfileFilter;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.*;
import java.util.stream.Collectors;

public class RelationshipInferrer {

    private static final int DISTINCT_THRESHOLD_IN_MEMORY = 10000;

    private final SqlDialect dialect;

    public RelationshipInferrer(SqlDialect dialect) {
        this.dialect = dialect;
    }

    public List<Relationship> infer(Connection conn, Map<String, TableMeta> tables,
                                    Map<String, ColumnProfile> profiles) throws SQLException {
        List<ColumnMeta> sources = new ArrayList<>();
        List<ColumnMeta> targets = new ArrayList<>();

        for (TableMeta table : tables.values()) {
            if (table.getRowCount() <= 0) continue;
            for (ColumnMeta col : table.getColumns()) {
                ColumnProfile p = profiles.get(col.getFullName());
                if (p == null) continue;
                if (ProfileFilter.isRelationshipSource(col, p.getDistinctCount())) {
                    sources.add(col);
                }
                if (ProfileFilter.isRelationshipTarget(col, p.getDistinctCount(), p.getNonNullCount())) {
                    targets.add(col);
                }
            }
        }

        // Decide overlap strategy: load distinct values into memory or use SQL
        boolean useInMemory = shouldUseInMemory(profiles, sources, targets);
        Map<String, Set<String>> distinctCache = new HashMap<>();

        if (useInMemory) {
            Set<String> allKeys = new LinkedHashSet<>();
            sources.forEach(c -> allKeys.add(c.getFullName()));
            targets.forEach(c -> allKeys.add(c.getFullName()));
            for (String key : allKeys) {
                // Find the column meta
                ColumnMeta col = findColumn(key, tables);
                if (col == null) continue;
                TableMeta table = tables.get(col.getTableFullName());
                if (table == null) continue;
                distinctCache.put(key, loadDistinctValues(conn, table, col));
            }
        }

        List<Relationship> relationships = new ArrayList<>();
        int total = sources.size();

        for (int i = 0; i < total; i++) {
            ColumnMeta source = sources.get(i);
            ColumnProfile sourceProfile = profiles.get(source.getFullName());
            if (sourceProfile == null || sourceProfile.getDistinctCount() <= 0) continue;

            List<ColumnMeta> candidates = findCandidates(source, targets);
            Relationship best = null;
            boolean bestHasSameName = false;

            for (ColumnMeta target : candidates) {
                if (source.getFullName().equals(target.getFullName())) continue;
                if (source.getSchema().equals(target.getSchema())
                        && source.getTable().equals(target.getTable())
                        && source.getName().equals(target.getName())) continue;

                long overlap;
                if (useInMemory) {
                    Set<String> sv = distinctCache.getOrDefault(source.getFullName(), Set.of());
                    Set<String> tv = distinctCache.getOrDefault(target.getFullName(), Set.of());
                    overlap = overlapCount(sv, tv);
                } else {
                    overlap = computeOverlapSql(conn, tables, source, target);
                }

                if (overlap == 0) continue;

                ColumnProfile targetProfile = profiles.get(target.getFullName());
                if (targetProfile == null) continue;

                double srcCov = (double) overlap / Math.max(sourceProfile.getDistinctCount(), 1);
                double tgtCov = (double) overlap / Math.max(targetProfile.getDistinctCount(), 1);

                String srcNorm = ProfileFilter.normalizeName(source.getName());
                String tgtNorm = ProfileFilter.normalizeName(target.getName());
                boolean sameName = srcNorm.equals(tgtNorm);
                boolean sameDomain = hasSameDomainPrefix(source, target);
                String srcStem = ProfileFilter.stem(source.getName());
                boolean stemHit = srcStem.length() >= 2
                        && ProfileFilter.normalizeName(target.getTable()).contains(srcStem);
                boolean strongHint = stemHit;

                double score = srcCov * 0.75 + tgtCov * 0.20
                        + (sameName ? 0.10 : 0.0)
                        + (sameDomain ? 0.05 : 0.0);

                String conf = classifyConfidence(srcCov, overlap, sameName, strongHint, source.getSchema().equals(target.getSchema()));

                if (!shouldKeep(source, target, srcCov, tgtCov, overlap, sameName)) continue;

                Relationship rel = new Relationship(source, target,
                        sourceProfile.getDistinctCount(), targetProfile.getDistinctCount(), overlap,
                        srcCov, tgtCov, conf, score, buildRationale(source, target, overlap, sourceProfile.getDistinctCount(), sameName, sameDomain));

                // Prefer same-name matches; among same-name, pick highest score
                if (best == null) {
                    best = rel;
                    bestHasSameName = sameName;
                } else if (sameName && !bestHasSameName) {
                    best = rel;
                    bestHasSameName = true;
                } else if (sameName == bestHasSameName && rel.getScore() > best.getScore()) {
                    best = rel;
                }
            }

            if (best != null) relationships.add(best);
            if ((i + 1) % 20 == 0) {
                System.out.printf("[Stage 3] Processed %d/%d source columns%n", i + 1, total);
            }
        }

        relationships.sort(Comparator
                .comparingInt((Relationship r) -> confidenceRank(r.getConfidence()))
                .thenComparing(Relationship::getScore, Comparator.reverseOrder()));

        System.out.printf("[Stage 3] Relationship inference complete. %d relationships found.%n", relationships.size());
        return relationships;
    }

    private List<ColumnMeta> findCandidates(ColumnMeta source, List<ColumnMeta> targets) {
        String srcNorm = ProfileFilter.normalizeName(source.getName());
        String srcStem = ProfileFilter.stem(source.getName());
        List<String> familyTokens = new ArrayList<>();
        if (srcStem.length() >= 2) familyTokens.add(srcStem);

        List<ColumnMeta> candidates = new ArrayList<>();
        for (ColumnMeta target : targets) {
            if (source.getFullName().equals(target.getFullName())) continue;
            String tgtNorm = ProfileFilter.normalizeName(target.getName());
            String tgtTableNorm = ProfileFilter.normalizeName(target.getTable());

            boolean sameName = srcNorm.equals(tgtNorm);
            boolean stemHit = srcStem.length() >= 2 && tgtTableNorm.contains(srcStem);
            boolean sameSchema = source.getSchema().equals(target.getSchema());
            boolean sameTableFamily = sameSchema && familyTokens.stream().anyMatch(tgtTableNorm::contains);

            // Cross-schema: source identifier stem matches common system tables
            boolean crossSchemaHit = !sameSchema && srcStem.length() >= 2
                    && (tgtTableNorm.contains("USER") || tgtTableNorm.contains("ORGANIZATION")
                        || tgtTableNorm.contains("ROLE"));

            if (sameName || stemHit || sameTableFamily || crossSchemaHit) {
                candidates.add(target);
            }
        }
        return candidates;
    }

    private boolean shouldKeep(ColumnMeta source, ColumnMeta target,
                               double srcCov, double tgtCov, long overlap, boolean sameName) {
        boolean sameTable = source.getSchema().equals(target.getSchema())
                && source.getTable().equals(target.getTable());
        boolean hierarchyHint = hasHierarchyHint(source);

        if (sameTable && !hierarchyHint) return false;
        if (sameName && srcCov >= 0.60 && overlap >= 5) return true;
        if (hierarchyHint && srcCov >= 0.75 && overlap >= 5) return true;
        return ((srcCov >= 0.90 && tgtCov >= 0.50) || (srcCov >= 0.75 && tgtCov >= 0.90)) && overlap >= 5;
    }

    private String classifyConfidence(double srcCov, long overlap, boolean sameName,
                                      boolean strongHint, boolean sameSchema) {
        if (srcCov >= 0.98 && overlap >= 5 && (sameName || strongHint)) return "高";
        if (srcCov >= 0.90 && overlap >= 5 && (sameSchema || sameName || strongHint)) return "高";
        if (srcCov >= 0.75 && overlap >= 5) return "中";
        return "低";
    }

    private String buildRationale(ColumnMeta source, ColumnMeta target,
                                  long overlap, long sourceDistinct,
                                  boolean sameName, boolean sameDomain) {
        List<String> parts = new ArrayList<>();
        if (sameName) parts.add("字段命名一致");
        String stem = ProfileFilter.stem(source.getName());
        if (stem.length() >= 2 && ProfileFilter.normalizeName(target.getTable()).contains(stem)) {
            parts.add("字段前缀与目标表缩写匹配");
        }
        if (source.getSchema().equals(target.getSchema()) && source.getTable().equals(target.getTable())
                && hasHierarchyHint(source)) {
            parts.add("同表层级关系");
        }
        if (sameDomain) {
            parts.add("位于同一业务域");
        } else if (!source.getSchema().equals(target.getSchema())) {
            parts.add("跨Schema关系");
        }
        parts.add("来源值域命中 " + overlap + "/" + sourceDistinct);
        return String.join("，", parts);
    }

    private boolean hasSameDomainPrefix(ColumnMeta a, ColumnMeta b) {
        String ap = domainPrefix(a.getTable());
        String bp = domainPrefix(b.getTable());
        return !ap.isEmpty() && ap.equals(bp);
    }

    private String domainPrefix(String tableName) {
        int idx = tableName.indexOf('_');
        return idx > 0 ? tableName.substring(0, idx).toUpperCase() : "";
    }

    private boolean hasHierarchyHint(ColumnMeta column) {
        String name = column.getName().toUpperCase();
        String comment = column.getComment() == null ? "" : column.getComment();
        return name.contains("PARENT") || name.contains("UP")
                || comment.contains("父") || comment.contains("上级");
    }

    private int confidenceRank(String confidence) {
        return switch (confidence) {
            case "高" -> 0;
            case "中" -> 1;
            default -> 2;
        };
    }

    // In-memory overlap
    private long overlapCount(Set<String> left, Set<String> right) {
        Set<String> smaller = left.size() <= right.size() ? left : right;
        Set<String> larger = smaller == left ? right : left;
        long count = 0;
        for (String v : smaller) {
            if (larger.contains(v)) count++;
        }
        return count;
    }

    private Set<String> loadDistinctValues(Connection conn, TableMeta table, ColumnMeta column) throws SQLException {
        Set<String> values = new HashSet<>();
        String qt = dialect.qualifiedTable(table.getSchema(), table.getName());
        String qc = dialect.quoteIdentifier(column.getName());
        String expr = dialect.renderValueExpression(column);
        String sql = "select distinct " + expr + " as v from " + qt + " where " + qc + " is not null";
        try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                String v = rs.getString(1);
                if (v != null && !v.isBlank()) values.add(v.trim().toUpperCase());
            }
        }
        return values;
    }

    // SQL-based overlap
    private long computeOverlapSql(Connection conn, Map<String, TableMeta> tables,
                                   ColumnMeta source, ColumnMeta target) throws SQLException {
        TableMeta st = tables.get(source.getTableFullName());
        TableMeta tt = tables.get(target.getTableFullName());
        if (st == null || tt == null) return 0;

        String se = dialect.renderValueExpression(source);
        String te = dialect.renderValueExpression(target);
        String sq = dialect.qualifiedTable(st.getSchema(), st.getName());
        String tq = dialect.qualifiedTable(tt.getSchema(), tt.getName());
        String sc = dialect.quoteIdentifier(source.getName());
        String tc = dialect.quoteIdentifier(target.getName());

        String sql = "select count(*) from ("
                + "select distinct " + se + " as v from " + sq + " where " + sc + " is not null"
                + ") s join ("
                + "select distinct " + te + " as v from " + tq + " where " + tc + " is not null"
                + ") t on s.v = t.v";
        try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(sql)) {
            return rs.next() ? rs.getLong(1) : 0;
        }
    }

    private boolean shouldUseInMemory(Map<String, ColumnProfile> profiles,
                                      List<ColumnMeta> sources, List<ColumnMeta> targets) {
        long maxDistinct = 0;
        for (ColumnMeta c : sources) {
            ColumnProfile p = profiles.get(c.getFullName());
            if (p != null) maxDistinct = Math.max(maxDistinct, p.getDistinctCount());
        }
        for (ColumnMeta c : targets) {
            ColumnProfile p = profiles.get(c.getFullName());
            if (p != null) maxDistinct = Math.max(maxDistinct, p.getDistinctCount());
        }
        return maxDistinct <= DISTINCT_THRESHOLD_IN_MEMORY;
    }

    private ColumnMeta findColumn(String fullName, Map<String, TableMeta> tables) {
        // fullName = schema.table.column
        String[] parts = fullName.split("\\.", 3);
        if (parts.length != 3) return null;
        TableMeta t = tables.get(parts[0] + "." + parts[1]);
        if (t == null) return null;
        for (ColumnMeta c : t.getColumns()) {
            if (c.getName().equals(parts[2])) return c;
        }
        return null;
    }
}
