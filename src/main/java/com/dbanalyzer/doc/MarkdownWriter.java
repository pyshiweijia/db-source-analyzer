package com.dbanalyzer.doc;

public class MarkdownWriter {

    public static String escape(String value) {
        if (value == null || value.isEmpty()) return "";
        return value.replace("|", "\\|").replace("\r", " ").replace("\n", " ").trim();
    }

    public static String pct(double value) {
        value = Math.max(0.0, Math.min(1.0, value));
        return String.format("%.1f%%", value * 100);
    }

    public static String formatTopValues(java.util.List<com.dbanalyzer.model.ColumnProfile.ValueCount> values) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) sb.append(" / ");
            var vc = values.get(i);
            String display = vc.value().isEmpty() ? "空串" : vc.value();
            sb.append(display).append("(").append(vc.count()).append(")");
        }
        return sb.toString();
    }
}
