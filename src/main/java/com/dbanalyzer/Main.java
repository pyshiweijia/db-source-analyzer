package com.dbanalyzer;

import com.dbanalyzer.config.AnalysisConfig;
import com.dbanalyzer.config.DbType;
import com.dbanalyzer.dialect.MySqlDialect;
import com.dbanalyzer.dialect.OracleDialect;
import com.dbanalyzer.dialect.SqlDialect;
import com.dbanalyzer.doc.QualityDocGenerator;
import com.dbanalyzer.doc.RelationshipDocGenerator;
import com.dbanalyzer.doc.StructureDocGenerator;
import com.dbanalyzer.extract.MetadataExtractor;
import com.dbanalyzer.extract.MySqlMetadataExtractor;
import com.dbanalyzer.extract.OracleMetadataExtractor;
import com.dbanalyzer.model.ColumnProfile;
import com.dbanalyzer.model.Relationship;
import com.dbanalyzer.model.TableMeta;
import com.dbanalyzer.profile.ColumnProfiler;
import com.dbanalyzer.relation.RelationshipInferrer;
import com.dbanalyzer.util.ConnectionFactory;
import com.dbanalyzer.util.CsvUtil;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class Main {

    private static final DateTimeFormatter DIR_TS = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    public static void main(String[] args) {
        if (args.length < 2 || !"--config".equals(args[0])) {
            System.err.println("Usage: java com.dbanalyzer.Main --config <path/to/config.json>");
            System.exit(2);
        }

        Path configPath = Paths.get(args[1]).toAbsolutePath().normalize();
        if (!Files.exists(configPath)) {
            System.err.println("Config file not found: " + configPath);
            System.exit(2);
        }

        try {
            AnalysisConfig config = loadConfig(configPath);
            config.validate();
            run(config);
        } catch (Exception e) {
            System.err.println("Analysis failed: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }

    private static AnalysisConfig loadConfig(Path path) throws IOException {
        Gson gson = new GsonBuilder().create();
        // Custom deserialization: dbType string -> enum
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            var raw = gson.fromJson(reader, java.util.Map.class);
            String json = gson.toJson(raw);
            // Re-parse with dbType handled
            AnalysisConfig config = gson.fromJson(json, AnalysisConfig.class);
            // Gson may not handle enum case-insensitively, so handle manually
            if (config.getDbType() == null && raw.containsKey("dbType")) {
                String dbTypeStr = raw.get("dbType").toString().toUpperCase();
                // Use reflection-free approach: rebuild with proper type
                json = json.replace("\"dbType\":\"" + raw.get("dbType") + "\"",
                        "\"dbType\":\"" + dbTypeStr + "\"");
                config = gson.fromJson(json, AnalysisConfig.class);
            }
            return config;
        }
    }

    private static void run(AnalysisConfig config) throws Exception {
        String timestamp = LocalDateTime.now().format(DIR_TS);
        Path outputRoot = Paths.get(config.getOutputRoot()).toAbsolutePath().normalize();
        Path batchDir = outputRoot.resolve(config.getTaskName() + "_" + timestamp);
        Path metadataDir = batchDir.resolve("metadata");
        Path finalDir = batchDir.resolve("final");
        Files.createDirectories(metadataDir);
        Files.createDirectories(finalDir);

        System.out.println("=== Source Database Analyzer ===");
        System.out.println("Task: " + config.getTaskName());
        System.out.println("Database: " + config.getDbType());
        System.out.println("Host: " + config.getHost() + ":" + config.getPort());
        System.out.println("Schemas: " + config.getSchemas());
        System.out.println("Output: " + batchDir);
        System.out.println();

        // Load JDBC driver
        ConnectionFactory.loadDriver(config.getDbType());

        SqlDialect dialect = config.getDbType() == DbType.MYSQL
                ? new MySqlDialect() : new OracleDialect();

        // Stage 1: Metadata extraction
        System.out.println("--- Stage 1: Metadata Extraction ---");
        MetadataExtractor extractor = config.getDbType() == DbType.MYSQL
                ? new MySqlMetadataExtractor() : new OracleMetadataExtractor();
        try (Connection conn = ConnectionFactory.create(config)) {
            extractor.extractAll(conn, config.getSchemas(), metadataDir);
        }

        // Load metadata from CSVs
        Map<String, TableMeta> tables = CsvUtil.loadMetadata(metadataDir);
        System.out.println("Loaded " + tables.size() + " tables from metadata.");

        // Stage 2: Column profiling
        System.out.println("\n--- Stage 2: Column Profiling ---");
        Map<String, ColumnProfile> profiles = new LinkedHashMap<>();
        ColumnProfiler profiler = new ColumnProfiler(dialect);
        try (Connection conn = ConnectionFactory.create(config)) {
            profiler.profileAll(conn, tables, profiles);
        }

        // Stage 3: Relationship inference
        System.out.println("\n--- Stage 3: Relationship Inference ---");
        List<Relationship> relationships;
        RelationshipInferrer inferrer = new RelationshipInferrer(dialect);
        try (Connection conn = ConnectionFactory.create(config)) {
            relationships = inferrer.infer(conn, tables, profiles);
        }

        // Stage 4: Document generation
        System.out.println("\n--- Stage 4: Document Generation ---");
        new StructureDocGenerator().generate(
                finalDir.resolve("01_来源库结构说明.md"), config.getSchemas(), tables, profiles);
        new RelationshipDocGenerator().generate(
                finalDir.resolve("02_来源库关系说明.md"), config.getSchemas(), tables, relationships);
        new QualityDocGenerator().generate(
                finalDir.resolve("03_来源库数据质量分析.md"), config.getSchemas(), tables, profiles, relationships);

        System.out.println("\n=== Analysis complete ===");
        System.out.println("Metadata: " + metadataDir);
        System.out.println("Documents: " + finalDir);
    }
}
