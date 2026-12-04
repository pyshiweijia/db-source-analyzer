package com.dbanalyzer.comment;

import com.dbanalyzer.model.ColumnMeta;
import com.dbanalyzer.model.TableMeta;
import com.dbanalyzer.model.TaggedComment;
import com.dbanalyzer.model.TaggedComment.CommentOrigin;

import java.util.Locale;

public class CommentResolver {

    public TaggedComment resolveTable(TableMeta table) {
        String raw = table.getComment();
        if (raw != null && !raw.isBlank()) {
            return new TaggedComment(raw.trim(), CommentOrigin.NATIVE);
        }
        String inferred = inferTableComment(table.getName());
        return new TaggedComment(inferred, CommentOrigin.INFERRED);
    }

    public TaggedComment resolveColumn(ColumnMeta column) {
        String raw = column.getComment();
        if (raw != null && !raw.isBlank()) {
            return new TaggedComment(raw.trim(), CommentOrigin.NATIVE);
        }
        String inferred = inferColumnComment(column.getName(), column.getDataType());
        return new TaggedComment(inferred, CommentOrigin.INFERRED);
    }

    private String inferTableComment(String tableName) {
        String upper = tableName.toUpperCase(Locale.ROOT);
        // Domain prefix grouping
        int underscoreIdx = upper.indexOf('_');
        if (underscoreIdx > 0) {
            String prefix = upper.substring(0, underscoreIdx);
            String rest = upper.substring(underscoreIdx + 1);
            return prefix + "域-" + humanize(rest) + "表";
        }
        return humanize(upper) + "表";
    }

    private String inferColumnComment(String columnName, String dataType) {
        String upper = columnName.toUpperCase(Locale.ROOT).replace("_", "");
        String upperRaw = columnName.toUpperCase(Locale.ROOT);

        // Exact matches
        if (upper.equals("ID")) return "主键ID";
        if (upper.equals("NAME") || upper.equals("MC") || upper.equals("XM")) return "名称";
        if (upper.equals("STATUS") || upper.equals("STATE") || upper.equals("ZT")) return "状态";
        if (upper.equals("TYPE") || upper.equals("LX")) return "类型";
        if (upper.equals("FLAG") || upper.equals("BJ")) return "标记";
        if (upper.equals("CODE") || upper.equals("DM") || upper.equals("BH")) return "编码";
        if (upper.equals("REMARK") || upper.equals("BZ")) return "备注";

        // Suffix-based inference
        if (upper.endsWith("ID")) return removeSuffix(upperRaw, "ID") + " ID";
        if (upper.endsWith("NO")) return removeSuffix(upperRaw, "NO") + " 编号";
        if (upper.endsWith("CODE")) return removeSuffix(upperRaw, "CODE") + " 编码";
        if (upper.endsWith("NAME")) return removeSuffix(upperRaw, "NAME") + " 名称";
        if (upper.endsWith("STATUS")) return removeSuffix(upperRaw, "STATUS") + " 状态";
        if (upper.endsWith("STATE")) return removeSuffix(upperRaw, "STATE") + " 状态";
        if (upper.endsWith("TYPE")) return removeSuffix(upperRaw, "TYPE") + " 类型";
        if (upper.endsWith("FLAG")) return removeSuffix(upperRaw, "FLAG") + " 标记";
        if (upper.endsWith("DATE") || upper.endsWith("TIME") || upper.endsWith("DT")) return removeSuffix(upperRaw, "DATE", "TIME", "DT") + " 时间";
        if (upper.endsWith("MC")) return removeSuffix(upperRaw, "MC") + " 名称";
        if (upper.endsWith("XM")) return removeSuffix(upperRaw, "XM") + " 姓名";
        if (upper.endsWith("ZT")) return removeSuffix(upperRaw, "ZT") + " 状态";
        if (upper.endsWith("LX")) return removeSuffix(upperRaw, "LX") + " 类型";
        if (upper.endsWith("BJ")) return removeSuffix(upperRaw, "BJ") + " 标记";
        if (upper.endsWith("DM")) return removeSuffix(upperRaw, "DM") + " 代码";
        if (upper.endsWith("BH")) return removeSuffix(upperRaw, "BH") + " 编号";
        if (upper.endsWith("BSM")) return removeSuffix(upperRaw, "BSM") + " 标识码";
        if (upper.endsWith("YWH")) return removeSuffix(upperRaw, "YWH") + " 业务号";
        if (upper.endsWith("BDCDYH")) return removeSuffix(upperRaw, "BDCDYH") + " 不动产单元号";
        if (upper.endsWith("HM")) return removeSuffix(upperRaw, "HM") + " 号码";
        if (upper.endsWith("ZH")) return removeSuffix(upperRaw, "ZH") + " 账号";
        if (upper.endsWith("MJ")) return removeSuffix(upperRaw, "MJ") + " 面积";

        // Prefix-based inference
        if (upper.startsWith("IS")) {
            String rest = removePrefix(columnName, "IS");
            // rest 为空白（如 "IS_"）或未发生剥离（如恰为 "IS"）时落到 fallback humanize
            if (!rest.isBlank() && !rest.equals(columnName)) return rest + " 标识(布尔)";
        }
        if (upper.startsWith("CREATE") || upper.startsWith("CJ")) return "创建" + inferAuditSuffix(upper);
        if (upper.startsWith("UPDATE") || upper.startsWith("XG") || upper.startsWith("MODIFY")) return "更新" + inferAuditSuffix(upper);

        // Fallback: just return the column name itself
        return humanize(upperRaw);
    }

    private String inferAuditSuffix(String upper) {
        if (upper.contains("TIME") || upper.contains("DATE") || upper.contains("SJ") || upper.contains("RQ")) return "时间";
        if (upper.contains("USER") || upper.contains("BY") || upper.contains("R")) return "人";
        return "信息";
    }

    private String removeSuffix(String name, String... suffixes) {
        String upper = name.toUpperCase(Locale.ROOT);
        for (String suffix : suffixes) {
            if (upper.endsWith(suffix) && name.length() > suffix.length()) {
                String result = name.substring(0, name.length() - suffix.length());
                // Remove trailing underscore
                if (result.endsWith("_")) result = result.substring(0, result.length() - 1);
                return result;
            }
        }
        return name;
    }

    private String removePrefix(String name, String... prefixes) {
        String upper = name.toUpperCase(Locale.ROOT);
        for (String prefix : prefixes) {
            if (upper.startsWith(prefix) && name.length() > prefix.length()) {
                String result = name.substring(prefix.length());
                // Remove leading underscore
                while (result.startsWith("_")) result = result.substring(1);
                return result;
            }
        }
        return name;
    }

    private String humanize(String name) {
        return name.replace("_", " ").trim();
    }
}
