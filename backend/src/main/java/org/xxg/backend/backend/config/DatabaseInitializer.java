package org.xxg.backend.backend.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import jakarta.annotation.PostConstruct;
import javax.sql.DataSource;

@Configuration
public class DatabaseInitializer {

    @Autowired
    private DataSource dataSource;

    @PostConstruct
    public void init() {
        try {
            ResourceDatabasePopulator resourceDatabasePopulator = new ResourceDatabasePopulator(false, false, "UTF-8", new ClassPathResource("schema-advanced.sql"));
            resourceDatabasePopulator.setContinueOnError(true);
            resourceDatabasePopulator.execute(dataSource);
        } catch (Exception e) {
            System.err.println("Failed to initialize advanced schema: " + e.getMessage());
        }
        try {
            ResourceDatabasePopulator phoneSmsPopulator = new ResourceDatabasePopulator(false, false, "UTF-8", new ClassPathResource("schema-phone-sms.sql"));
            phoneSmsPopulator.setContinueOnError(true);
            phoneSmsPopulator.execute(dataSource);
        } catch (Exception e) {
            System.err.println("Failed to initialize phone SMS schema: " + e.getMessage());
        }

        try (java.sql.Connection conn = dataSource.getConnection();
             java.sql.Statement stmt = conn.createStatement()) {
            stmt.execute("ALTER TABLE phone_card_bindings ADD COLUMN membership_days INT NOT NULL DEFAULT 0 AFTER expires_at");
            System.out.println("Successfully added phone_card_bindings.membership_days column.");
        } catch (Exception e) {
            System.out.println("phone_card_bindings.membership_days migration skipped: " + e.getMessage());
        }

        try (java.sql.Connection conn = dataSource.getConnection();
             java.sql.Statement stmt = conn.createStatement()) {
            stmt.execute("ALTER TABLE phone_card_bindings ADD COLUMN success_count INT NOT NULL DEFAULT 0 AFTER membership_days");
            System.out.println("Successfully added phone_card_bindings.success_count column.");
        } catch (Exception e) {
            System.out.println("phone_card_bindings.success_count migration skipped: " + e.getMessage());
        }

        try (java.sql.Connection conn = dataSource.getConnection();
             java.sql.Statement stmt = conn.createStatement()) {
            stmt.execute("ALTER TABLE phone_card_bindings ADD COLUMN max_success_count INT NOT NULL DEFAULT 2 AFTER success_count");
            System.out.println("Successfully added phone_card_bindings.max_success_count column.");
        } catch (Exception e) {
            System.out.println("phone_card_bindings.max_success_count migration skipped: " + e.getMessage());
        }

        try (java.sql.Connection conn = dataSource.getConnection();
             java.sql.Statement stmt = conn.createStatement()) {
            stmt.execute("UPDATE phone_card_bindings SET success_count = 1 WHERE status = 'used' AND success_count = 0");
        } catch (Exception e) {
            System.out.println("phone_card_bindings success_count backfill skipped: " + e.getMessage());
        }
        
        // Force update columns to ensure length is sufficient (in case schema.sql didn't run or was old)
        try {
            java.sql.Connection conn = dataSource.getConnection();
            java.sql.Statement stmt = conn.createStatement();
            try {
                stmt.execute("ALTER TABLE cards MODIFY COLUMN card_key VARCHAR(512)");
                stmt.execute("ALTER TABLE cards MODIFY COLUMN encrypted_key VARCHAR(255)");
                stmt.execute("ALTER TABLE cards MODIFY COLUMN encryption_type VARCHAR(50)");
                System.out.println("Successfully updated cards table columns.");
            } catch (Exception e) {
                System.out.println("Column update might have failed (ignore if already updated): " + e.getMessage());
            } finally {
                stmt.close();
                conn.close();
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        // Migrate plaintext passwords in admins table
        try {
            java.sql.Connection conn = dataSource.getConnection();
            java.sql.Statement stmt = conn.createStatement();
            java.sql.ResultSet rs = stmt.executeQuery("SELECT id, password FROM admins");
            
            org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder encoder = new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder();
            
            while (rs.next()) {
                long id = rs.getLong("id");
                String pwd = rs.getString("password");
                
                // Simple check: if password length < 50, it's likely plaintext (BCrypt is 60 chars)
                // Or if it doesn't start with $2a$ or $2y$
                boolean isPlain = false;
                if (pwd == null || pwd.length() < 50) {
                    isPlain = true;
                } else if (!pwd.startsWith("$2a$") && !pwd.startsWith("$2y$")) {
                    isPlain = true;
                }
                
                if (isPlain) {
                    String newHash = encoder.encode(pwd);
                    java.sql.PreparedStatement ps = conn.prepareStatement("UPDATE admins SET password = ? WHERE id = ?");
                    ps.setString(1, newHash);
                    ps.setLong(2, id);
                    ps.executeUpdate();
                    ps.close();
                    System.out.println("Migrated plaintext password for admin id: " + id);
                }
            }
            rs.close();
            stmt.close();
            conn.close();
        } catch (Exception e) {
             System.out.println("Password migration check failed: " + e.getMessage());
        }
    }
}
