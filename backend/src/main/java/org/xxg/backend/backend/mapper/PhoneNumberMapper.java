package org.xxg.backend.backend.mapper;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.xxg.backend.backend.entity.PhoneNumber;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;

@Repository
public class PhoneNumberMapper {
    private final JdbcTemplate jdbcTemplate;

    public PhoneNumberMapper(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void upsert(String phone, String keyword, String notes) {
        String sql = "INSERT INTO phone_numbers (phone, keyword, notes, status) VALUES (?, ?, ?, 'available') " +
                "ON DUPLICATE KEY UPDATE keyword = VALUES(keyword), notes = VALUES(notes)";
        jdbcTemplate.update(sql, phone, keyword, notes);
    }

    public List<PhoneNumber> findAll(String status) {
        if (status == null || status.isEmpty()) {
            return jdbcTemplate.query("SELECT * FROM phone_numbers ORDER BY id DESC", rowMapper);
        }
        return jdbcTemplate.query("SELECT * FROM phone_numbers WHERE status = ? ORDER BY id DESC", rowMapper, status);
    }

    public PhoneNumber findById(Long id) {
        try {
            return jdbcTemplate.queryForObject("SELECT * FROM phone_numbers WHERE id = ?", rowMapper, id);
        } catch (EmptyResultDataAccessException e) {
            return null;
        }
    }

    public int markBound(Long id, boolean reused) {
        String sql = "UPDATE phone_numbers SET status = 'bound', reuse_count = reuse_count + ?, cooldown_until = NULL WHERE id = ? " +
                "AND status IN ('available','cooldown')";
        return jdbcTemplate.update(sql, reused ? 1 : 0, id);
    }

    public void updateStatus(Long id, String status) {
        jdbcTemplate.update("UPDATE phone_numbers SET status = ? WHERE id = ?", status, id);
    }

    public void markCooldown(Long id, LocalDateTime cooldownUntil) {
        jdbcTemplate.update("UPDATE phone_numbers SET status = 'cooldown', cooldown_until = ?, last_used_at = ? WHERE id = ?",
                Timestamp.valueOf(cooldownUntil), Timestamp.valueOf(LocalDateTime.now()), id);
    }

    public void markConsumed(Long id) {
        jdbcTemplate.update("UPDATE phone_numbers SET status = 'consumed', last_used_at = ? WHERE id = ?",
                Timestamp.valueOf(LocalDateTime.now()), id);
    }

    public void markAvailableAfterRevoke(Long id) {
        jdbcTemplate.update("UPDATE phone_numbers SET status = 'available', cooldown_until = NULL WHERE id = ?", id);
    }

    public int clearExpiredCooldowns() {
        return jdbcTemplate.update("UPDATE phone_numbers SET status = 'available', cooldown_until = NULL WHERE status = 'cooldown' AND (cooldown_until IS NULL OR cooldown_until <= NOW())");
    }

    public int clearCooldown(Long id) {
        return jdbcTemplate.update("UPDATE phone_numbers SET status = 'available', cooldown_until = NULL WHERE id = ? AND status = 'cooldown'", id);
    }

    public int countByStatus(String status) {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM phone_numbers WHERE status = ?", Integer.class, status);
        return count == null ? 0 : count;
    }

    public int deleteCascade(Long id) {
        jdbcTemplate.update(
                "DELETE e FROM sms_attempt_events e " +
                        "JOIN sms_attempts a ON a.id = e.attempt_id " +
                        "JOIN phone_card_bindings b ON b.id = a.binding_id " +
                        "WHERE b.phone_number_id = ?",
                id);
        jdbcTemplate.update(
                "DELETE a FROM sms_attempts a " +
                        "JOIN phone_card_bindings b ON b.id = a.binding_id " +
                        "WHERE b.phone_number_id = ?",
                id);
        jdbcTemplate.update("DELETE FROM phone_card_bindings WHERE phone_number_id = ?", id);
        return jdbcTemplate.update("DELETE FROM phone_numbers WHERE id = ?", id);
    }

    public int deleteConsumedCascade() {
        int count = countByStatus("consumed");
        if (count == 0) {
            return 0;
        }
        jdbcTemplate.update(
                "DELETE e FROM sms_attempt_events e " +
                        "JOIN sms_attempts a ON a.id = e.attempt_id " +
                        "JOIN phone_card_bindings b ON b.id = a.binding_id " +
                        "JOIN phone_numbers p ON p.id = b.phone_number_id " +
                        "WHERE p.status = 'consumed'");
        jdbcTemplate.update(
                "DELETE a FROM sms_attempts a " +
                        "JOIN phone_card_bindings b ON b.id = a.binding_id " +
                        "JOIN phone_numbers p ON p.id = b.phone_number_id " +
                        "WHERE p.status = 'consumed'");
        jdbcTemplate.update(
                "DELETE b FROM phone_card_bindings b " +
                        "JOIN phone_numbers p ON p.id = b.phone_number_id " +
                        "WHERE p.status = 'consumed'");
        jdbcTemplate.update("DELETE FROM phone_numbers WHERE status = 'consumed'");
        return count;
    }

    public java.util.Map<String, Object> stats() {
        return jdbcTemplate.queryForMap(
                "SELECT COUNT(*) totalPhones, " +
                        "SUM(status='available') availablePhones, " +
                        "SUM(status='bound') boundPhones, " +
                        "SUM(status='receiving') receivingPhones, " +
                        "SUM(status='consumed') consumedPhones, " +
                        "SUM(status='cooldown') cooldownPhones, " +
                        "SUM(status='blacklisted') blacklistedPhones, " +
                        "COALESCE(SUM(reuse_count),0) reuseCount FROM phone_numbers");
    }

    private final RowMapper<PhoneNumber> rowMapper = (rs, rowNum) -> {
        PhoneNumber item = new PhoneNumber();
        item.setId(rs.getLong("id"));
        item.setPhone(rs.getString("phone"));
        item.setKeyword(rs.getString("keyword"));
        item.setStatus(rs.getString("status"));
        item.setNotes(rs.getString("notes"));
        item.setReuseCount(rs.getInt("reuse_count"));
        if (rs.getTimestamp("cooldown_until") != null) item.setCooldownUntil(rs.getTimestamp("cooldown_until").toLocalDateTime());
        if (rs.getTimestamp("last_used_at") != null) item.setLastUsedAt(rs.getTimestamp("last_used_at").toLocalDateTime());
        if (rs.getTimestamp("created_at") != null) item.setCreatedAt(rs.getTimestamp("created_at").toLocalDateTime());
        if (rs.getTimestamp("updated_at") != null) item.setUpdatedAt(rs.getTimestamp("updated_at").toLocalDateTime());
        return item;
    };
}
