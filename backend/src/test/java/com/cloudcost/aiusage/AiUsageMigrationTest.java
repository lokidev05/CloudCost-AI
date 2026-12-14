package com.cloudcost.aiusage;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AiUsageMigrationTest {
    @Test void baselinesAnExistingSchemaAndPreservesExistingRows() throws Exception {
        DriverManagerDataSource ds=new DriverManagerDataSource(
            "jdbc:h2:mem:ai_migration_preservation;MODE=PostgreSQL;DB_CLOSE_DELAY=-1","sa","");
        try(Connection connection=ds.getConnection(); Statement statement=connection.createStatement()) {
            statement.execute("CREATE TABLE billing_records (id BIGINT PRIMARY KEY, provider VARCHAR(40))");
            statement.execute("INSERT INTO billing_records(id, provider) VALUES (7, 'AWS')");
        }
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").baselineOnMigrate(true)
            .baselineVersion("0").load().migrate();
        try(Connection connection=ds.getConnection(); Statement statement=connection.createStatement()) {
            try(ResultSet rows=statement.executeQuery("SELECT provider FROM billing_records WHERE id=7")) {
                assertTrue(rows.next()); assertEquals("AWS",rows.getString(1));
            }
            try(ResultSet rows=statement.executeQuery("SELECT COUNT(*) FROM ai_usage_events")) {
                assertTrue(rows.next()); assertEquals(0,rows.getInt(1));
            }
            try(ResultSet rows=statement.executeQuery("SELECT COUNT(*) FROM ai_pricing_snapshots")) {
                assertTrue(rows.next()); assertEquals(0,rows.getInt(1));
            }
            try(ResultSet rows=statement.executeQuery(
                    "SELECT COUNT(*) FROM \"flyway_schema_history\" WHERE \"version\"='2'")) {
                assertTrue(rows.next()); assertEquals(1,rows.getInt(1));
            }
            try(ResultSet rows=statement.executeQuery(
                    "SELECT COUNT(*) FROM INFORMATION_SCHEMA.INDEXES WHERE INDEX_NAME='IDX_AI_USAGE_MODEL_TIME'")) {
                assertTrue(rows.next()); assertEquals(1,rows.getInt(1));
            }
        }
    }
}
