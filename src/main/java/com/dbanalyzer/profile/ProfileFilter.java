package com.dbanalyzer.profile;

import com.dbanalyzer.model.ColumnMeta;

import java.util.Locale;

public class ProfileFilter {

    private static final String[] IDENT_SUFFIXES = {
        "ID", "NO", "CODE", "BSM", "DYH", "BH", "DM", "HM", "ZH", "YWH", "BDCDYH", "USERCODE"
    };
    private static final String[] STATUS_SUFFIXES = {
        "ZT", "LX", "BJ", "FLAG", "STATE", "STATUS", "TYPE"
    };
    private static final String[] NAME_SUFFIXES = {"MC", "XM", "NAME"};

    /**
     * All columns are profiled. LOB types get lightweight profiling (null rate only)
     * inside ColumnProfiler.
     */
    public static boolean shouldProfile(ColumnMeta column) {
        return true;
    }

    public static boolean looksLikeIdentifier(ColumnMeta column) {
        return looksLikeIdentifier(column.getUpperName());
    }

    public static boolean looksLikeIdentifier(String upperName) {
        for (String suffix : IDENT_SUFFIXES) {
            if (upperName.endsWith(suffix)) return true;
        }
        return false;
    }

    public static boolean looksLikeStatus(ColumnMeta column) {
        return looksLikeStatus(column.getUpperName());
    }

    public static boolean looksLikeStatus(String upperName) {
        for (String suffix : STATUS_SUFFIXES) {
            if (upperName.endsWith(suffix)) return true;
        }
        return upperName.startsWith("IS");
    }

    public static boolean looksLikeName(ColumnMeta column) {
        String upper = column.getUpperName();
        for (String suffix : NAME_SUFFIXES) {
            if (upper.endsWith(suffix)) return true;
        }
        return false;
    }

    public static boolean isRelationshipSource(ColumnMeta column, long distinctCount) {
        if (column.isPrimaryKey()) return false;
        if (distinctCount <= 0) return false;
        String upper = column.getUpperName();
        if (looksLikeStatus(upper)) return false;
        return looksLikeIdentifier(upper);
    }

    public static boolean isRelationshipTarget(ColumnMeta column, long distinctCount, long nonNullCount) {
        if (column.isPrimaryKey() || column.isUniqueKey()) return distinctCount > 0;
        if (!looksLikeIdentifier(column.getUpperName())) return false;
        if (nonNullCount == 0) return false;
        return distinctCount >= 5 && (double) distinctCount / nonNullCount >= 0.95;
    }

    public static String normalizeName(String name) {
        return name.toUpperCase(Locale.ROOT).replace("_", "");
    }

    public static String stem(String name) {
        String upper = normalizeName(name);
        // Longest suffix first to avoid partial matches
        String[] orderedSuffixes = {
            "BDCDYH", "USERCODE", "YWH", "BSM", "CODE", "DYH", "NO", "ID", "BH", "DM", "HM", "ZH"
        };
        for (String suffix : orderedSuffixes) {
            if (upper.endsWith(suffix) && upper.length() > suffix.length()) {
                return upper.substring(0, upper.length() - suffix.length());
            }
        }
        return "";
    }
}
