package com.dbanalyzer.config;

import java.util.List;

public class AnalysisConfig {
    private String taskName;
    private String outputRoot;
    private DbType dbType;
    private String host;
    private int port;
    private String user;
    private String password;
    private List<String> schemas;
    private String serviceName;

    public String getTaskName() { return taskName; }
    public String getOutputRoot() { return outputRoot; }
    public DbType getDbType() { return dbType; }
    public String getHost() { return host; }
    public int getPort() { return port; }
    public String getUser() { return user; }
    public String getPassword() { return password; }
    public List<String> getSchemas() { return schemas; }
    public String getServiceName() { return serviceName; }

    public void validate() {
        if (taskName == null || taskName.isBlank()) throw new IllegalArgumentException("taskName is required");
        if (outputRoot == null || outputRoot.isBlank()) throw new IllegalArgumentException("outputRoot is required");
        if (dbType == null) throw new IllegalArgumentException("dbType is required (MYSQL or ORACLE)");
        if (host == null || host.isBlank()) throw new IllegalArgumentException("host is required");
        if (port <= 0) throw new IllegalArgumentException("port must be positive");
        if (user == null || user.isBlank()) throw new IllegalArgumentException("user is required");
        if (password == null) throw new IllegalArgumentException("password is required");
        if (schemas == null || schemas.isEmpty()) throw new IllegalArgumentException("schemas is required (non-empty array)");
        if (dbType == DbType.ORACLE && (serviceName == null || serviceName.isBlank())) {
            throw new IllegalArgumentException("serviceName is required for Oracle");
        }
    }
}
