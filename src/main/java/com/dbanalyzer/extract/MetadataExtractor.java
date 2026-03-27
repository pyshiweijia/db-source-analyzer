package com.dbanalyzer.extract;

import java.nio.file.Path;
import java.sql.Connection;
import java.util.List;

public interface MetadataExtractor {
    void extractAll(Connection conn, List<String> schemas, Path outputDir) throws Exception;
}
