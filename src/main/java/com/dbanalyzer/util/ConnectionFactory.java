package com.dbanalyzer.util;

import com.dbanalyzer.config.AnalysisConfig;
import com.dbanalyzer.config.DbType;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

public class ConnectionFactory {

    public static Connection create(AnalysisConfig config) throws SQLException {
        String url;
        if (config.getDbType() == DbType.MYSQL) {
            url = "jdbc:mysql://" + config.getHost() + ":" + config.getPort()
                    + "/?useUnicode=true&characterEncoding=UTF-8"
                    + "&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true"
                    + "&nullCatalogMeansCurrent=false";
        } else {
            url = "jdbc:oracle:thin:@//" + config.getHost() + ":" + config.getPort()
                    + "/" + config.getServiceName();
        }
        return DriverManager.getConnection(url, config.getUser(), config.getPassword());
    }

    public static void loadDriver(DbType dbType) {
        try {
            if (dbType == DbType.MYSQL) {
                Class.forName("com.mysql.cj.jdbc.Driver");
            } else {
                Class.forName("oracle.jdbc.OracleDriver");
            }
        } catch (ClassNotFoundException e) {
            throw new RuntimeException("JDBC driver not found. Ensure driver JAR is in classpath.", e);
        }
    }
}
