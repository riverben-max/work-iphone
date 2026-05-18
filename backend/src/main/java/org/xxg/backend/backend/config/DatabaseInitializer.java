package org.xxg.backend.backend.config;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;

@Configuration
public class DatabaseInitializer {

    @Autowired
    private DataSource dataSource;

    @PostConstruct
    public void init() {
        runSchema("advanced", "schema-advanced.sql");
        runSchema("phone SMS", "schema-phone-sms.sql");
        runSchema("HeroSMS", "schema-hero-sms.sql");
        runSchema("Spring Session", "schema-spring-session.sql");

        runLegacyMigrations();
        updateCardColumns();
        migratePlaintextAdminPasswords();
    }

    private void runSchema(String label, String resourceName) {
        try {
            ResourceDatabasePopulator populator = new ResourceDatabasePopulator(false, false, "UTF-8", new ClassPathResource(resourceName));
            populator.setContinueOnError(true);
            populator.execute(dataSource);
        } catch (Exception e) {
            System.err.println("Failed to initialize " + label + " schema: " + e.getMessage());
        }
    }

    private void runLegacyMigrations() {
        executeMigration("phone_card_bindings.membership_days",
                "ALTER TABLE phone_card_bindings ADD COLUMN membership_days INT NOT NULL DEFAULT 0 AFTER expires_at");
        executeMigration("phone_card_bindings.success_count",
                "ALTER TABLE phone_card_bindings ADD COLUMN success_count INT NOT NULL DEFAULT 0 AFTER membership_days");
        executeMigration("phone_card_bindings.max_success_count",
                "ALTER TABLE phone_card_bindings ADD COLUMN max_success_count INT NOT NULL DEFAULT 2 AFTER success_count");
        executeMigration("phone_card_bindings success_count backfill",
                "UPDATE phone_card_bindings SET success_count = 1 WHERE status = 'used' AND success_count = 0");

        executeMigration("hero_sms_attempts.provider_order_type",
                "ALTER TABLE hero_sms_attempts ADD COLUMN provider_order_type VARCHAR(32) NOT NULL DEFAULT 'rent' AFTER activation_id");
        executeMigration("hero_sms_attempts.provider_order_id",
                "ALTER TABLE hero_sms_attempts ADD COLUMN provider_order_id VARCHAR(64) AFTER provider_order_type");
        executeMigration("hero_sms_attempts.rent_expires_at",
                "ALTER TABLE hero_sms_attempts ADD COLUMN rent_expires_at DATETIME AFTER first_sms_seconds");
        executeMigration("hero_sms_attempts.ignored_sms_code",
                "ALTER TABLE hero_sms_attempts ADD COLUMN ignored_sms_code VARCHAR(64) AFTER sms_content");
        executeMigration("idx_hero_sms_attempts_provider_order_id",
                "CREATE INDEX idx_hero_sms_attempts_provider_order_id ON hero_sms_attempts(provider_order_id)");
        executeMigration("idx_hero_sms_attempts_rent_expires_at",
                "CREATE INDEX idx_hero_sms_attempts_rent_expires_at ON hero_sms_attempts(rent_expires_at)");
    }

    private void executeMigration(String label, String sql) {
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute(sql);
            System.out.println("Migration applied: " + label);
        } catch (Exception e) {
            System.out.println("Migration skipped: " + label + " - " + e.getMessage());
        }
    }

    private void updateCardColumns() {
        executeMigration("cards.card_key length", "ALTER TABLE cards MODIFY COLUMN card_key VARCHAR(512)");
        executeMigration("cards.encrypted_key length", "ALTER TABLE cards MODIFY COLUMN encrypted_key VARCHAR(255)");
        executeMigration("cards.encryption_type length", "ALTER TABLE cards MODIFY COLUMN encryption_type VARCHAR(50)");
    }

    private void migratePlaintextAdminPasswords() {
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT id, password FROM admins")) {
            BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
            while (rs.next()) {
                long id = rs.getLong("id");
                String password = rs.getString("password");
                if (isPlainPassword(password)) {
                    try (PreparedStatement ps = conn.prepareStatement("UPDATE admins SET password = ? WHERE id = ?")) {
                        ps.setString(1, encoder.encode(password));
                        ps.setLong(2, id);
                        ps.executeUpdate();
                    }
                    System.out.println("Migrated plaintext password for admin id: " + id);
                }
            }
        } catch (Exception e) {
            System.out.println("Password migration check failed: " + e.getMessage());
        }
    }

    private boolean isPlainPassword(String password) {
        return password == null || password.length() < 50 || (!password.startsWith("$2a$") && !password.startsWith("$2y$"));
    }
}
