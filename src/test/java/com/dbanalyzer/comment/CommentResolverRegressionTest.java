package com.dbanalyzer.comment;

import com.dbanalyzer.model.ColumnMeta;
import com.dbanalyzer.model.TaggedComment;

/**
 * 回归测试：CommentResolver 的 IS 前缀推断注释保留分隔下划线。
 *
 * inferColumnComment 第 80 行对 IS 前缀列返回 columnName.substring(2) + " 标识(布尔)"，
 * 当列名形如 IS_DELETED 时分隔下划线未被剥离，推断注释变为 "_DELETED 标识(布尔)"，
 * 该脏文本随 [推断] 标记写入交付文档。其余后缀分支均通过 removeSuffix 显式剥离下划线，
 * 唯独此前缀分支遗漏。
 *
 * 纯 JDK 17 单文件测试，不依赖测试框架。运行方式（仓库根目录）：
 *   java --source-path src/main/java src/test/java/com/dbanalyzer/comment/CommentResolverRegressionTest.java
 * 断言失败时输出 "expected [...] actual [...]" 并以退出码 1 结束；全部通过输出 PASS。
 */
public class CommentResolverRegressionTest {

    public static void main(String[] args) {
        CommentResolver resolver = new CommentResolver();

        // Case 1（缺陷用例）：IS_DELETED 的推断注释应为 "DELETED 标识(布尔)"。
        // 当前缺陷行为：substring(2) 保留分隔下划线，得到 "_DELETED 标识(布尔)"。
        check(resolver, "IS_DELETED", "DELETED 标识(布尔)");

        // Case 2（控制用例）：ISACTIVE 无下划线分隔，现有正确行为不得被破坏。
        check(resolver, "ISACTIVE", "ACTIVE 标识(布尔)");

        System.out.println("PASS");
    }

    private static void check(CommentResolver resolver, String columnName, String expected) {
        ColumnMeta column = new ColumnMeta(
                "TEST_SCHEMA", "TEST_TABLE", 1, columnName,
                "VARCHAR", "VARCHAR(1)", "Y", null);
        TaggedComment resolved = resolver.resolveColumn(column);
        String actual = resolved.text();
        if (!expected.equals(actual)) {
            System.out.println("expected [" + expected + "] actual [" + actual + "]");
            System.exit(1);
        }
    }
}
