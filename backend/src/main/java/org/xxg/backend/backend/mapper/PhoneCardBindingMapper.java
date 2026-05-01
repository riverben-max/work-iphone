package org.xxg.backend.backend.mapper;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;
import org.xxg.backend.backend.entity.PhoneCardBinding;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Repository
public class PhoneCardBindingMapper {
    private static final int DEFAULT_MAX_SUCCESS_COUNT = 2;
    private final JdbcTemplate jdbcTemplate;

    public PhoneCardBindingMapper(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Long insert(Long cardId, Long phoneNumberId, String tokenHash, String tokenSuffix, LocalDateTime expiresAt, int membershipDays) {
        String sql = "INSERT INTO phone_card_bindings (card_id, phone_number_id, token_hash, token_suffix, status, expires_at, membership_days, max_success_count) " +
                "VALUES (?, ?, ?, ?, 'pending', ?, ?, ?)";
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, cardId);
            ps.setLong(2, phoneNumberId);
            ps.setString(3, tokenHash);
            ps.setString(4, tokenSuffix);
            ps.setTimestamp(5, Timestamp.valueOf(expiresAt));
            ps.setInt(6, membershipDays);
            ps.setInt(7, DEFAULT_MAX_SUCCESS_COUNT);
            return ps;
        }, keyHolder);
        return keyHolder.getKey().longValue();
    }

    public PhoneCardBinding findByTokenHash(String tokenHash) {
        try {
            return jdbcTemplate.queryForObject("SELECT * FROM phone_card_bindings WHERE token_hash = ?", rowMapper, tokenHash);
        } catch (EmptyResultDataAccessException e) {
            return null;
        }
    }

    public PhoneCardBinding findById(Long id) {
        try {
            return jdbcTemplate.queryForObject("SELECT * FROM phone_card_bindings WHERE id = ?", rowMapper, id);
        } catch (EmptyResultDataAccessException e) {
            return null;
        }
    }

    public boolean hasAnyBinding(Long phoneNumberId) {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM phone_card_bindings WHERE phone_number_id = ?", Integer.class, phoneNumberId);
        return count != null && count > 0;
    }

    public int startReceiving(Long id) {
        return jdbcTemplate.update("UPDATE phone_card_bindings SET status = 'receiving' WHERE id = ? AND status IN ('pending','timeout','used') AND success_count < max_success_count AND expires_at > NOW()", id);
    }

    public void setCurrentAttempt(Long id, Long attemptId) {
        jdbcTemplate.update("UPDATE phone_card_bindings SET current_attempt_id = ? WHERE id = ?", attemptId, id);
    }

    public void markUsed(Long id) {
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        jdbcTemplate.update("UPDATE phone_card_bindings SET status = 'used', success_count = success_count + 1, used_at = COALESCE(used_at, ?) WHERE id = ? AND success_count < max_success_count",
                now, id);
    }

    public void markTerminal(Long id, String status) {
        jdbcTemplate.update("UPDATE phone_card_bindings SET status = ? WHERE id = ?", status, id);
    }

    public int revoke(Long id) {
        return jdbcTemplate.update("UPDATE phone_card_bindings SET status = 'revoked', revoked_at = ? WHERE id = ? AND status = 'pending'",
                Timestamp.valueOf(LocalDateTime.now()), id);
    }

    public int countTerminal() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM phone_card_bindings " +
                        "WHERE status IN ('error','timeout','expired','revoked') " +
                        "OR (status = 'used' AND success_count >= max_success_count)",
                Integer.class);
        return count == null ? 0 : count;
    }

    public int deleteTerminalCascade() {
        int count = countTerminal();
        if (count == 0) {
            return 0;
        }
        String terminalWhere = "b.status IN ('error','timeout','expired','revoked') OR (b.status = 'used' AND b.success_count >= b.max_success_count)";
        jdbcTemplate.update(
                "DELETE e FROM sms_attempt_events e " +
                        "JOIN sms_attempts a ON a.id = e.attempt_id " +
                        "JOIN phone_card_bindings b ON b.id = a.binding_id " +
                        "WHERE " + terminalWhere);
        jdbcTemplate.update(
                "DELETE a FROM sms_attempts a " +
                        "JOIN phone_card_bindings b ON b.id = a.binding_id " +
                        "WHERE " + terminalWhere);
        jdbcTemplate.update(
                "DELETE b FROM phone_card_bindings b " +
                        "WHERE " + terminalWhere);
        return count;
    }

    public int deleteCascade(Long id) {
        jdbcTemplate.update(
                "DELETE e FROM sms_attempt_events e " +
                        "JOIN sms_attempts a ON a.id = e.attempt_id " +
                        "WHERE a.binding_id = ?",
                id);
        jdbcTemplate.update("DELETE FROM sms_attempts WHERE binding_id = ?", id);
        return jdbcTemplate.update("DELETE FROM phone_card_bindings WHERE id = ?", id);
    }

    public List<Map<String, Object>> findAdminList(int limit, int offset) {
        String sql = "SELECT b.id, b.card_id cardId, b.status, b.token_suffix tokenSuffix, b.expires_at expiresAt, " +
                "b.membership_days membershipDays, b.success_count successCount, b.max_success_count maxSuccessCount, b.created_at createdAt, b.used_at usedAt, " +
                "p.phone, p.keyword, p.id phoneNumberId, c.card_key cardKey " +
                "FROM phone_card_bindings b " +
                "JOIN phone_numbers p ON p.id = b.phone_number_id " +
                "LEFT JOIN cards c ON c.id = b.card_id " +
                "WHERE b.status <> 'revoked' " +
                "ORDER BY b.id DESC LIMIT ? OFFSET ?";
        return jdbcTemplate.queryForList(sql, limit, offset);
    }

    public int countAll() {
        Integer total = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM phone_card_bindings WHERE status <> 'revoked'", Integer.class);
        return total == null ? 0 : total;
    }

    public Map<String, Object> stats() {
        return jdbcTemplate.queryForMap(
                "SELECT COUNT(*) totalBindings, " +
                        "SUM(status='pending') pendingLinks, " +
                        "SUM(status='receiving') receivingLinks, " +
                        "SUM(status='used') usedLinks, " +
                        "SUM(status='timeout') timeoutLinks, " +
                        "SUM(status='error') errorLinks, " +
                        "SUM(status='revoked') revokedLinks FROM phone_card_bindings");
    }

    private final RowMapper<PhoneCardBinding> rowMapper = (rs, rowNum) -> {
        PhoneCardBinding item = new PhoneCardBinding();
        item.setId(rs.getLong("id"));
        item.setCardId(rs.getLong("card_id"));
        item.setPhoneNumberId(rs.getLong("phone_number_id"));
        item.setTokenHash(rs.getString("token_hash"));
        item.setTokenSuffix(rs.getString("token_suffix"));
        item.setStatus(rs.getString("status"));
        long attemptId = rs.getLong("current_attempt_id");
        if (!rs.wasNull()) item.setCurrentAttemptId(attemptId);
        if (rs.getTimestamp("expires_at") != null) item.setExpiresAt(rs.getTimestamp("expires_at").toLocalDateTime());
        item.setMembershipDays(rs.getInt("membership_days"));
        item.setSuccessCount(rs.getInt("success_count"));
        item.setMaxSuccessCount(rs.getInt("max_success_count"));
        if (rs.getTimestamp("revoked_at") != null) item.setRevokedAt(rs.getTimestamp("revoked_at").toLocalDateTime());
        if (rs.getTimestamp("used_at") != null) item.setUsedAt(rs.getTimestamp("used_at").toLocalDateTime());
        if (rs.getTimestamp("created_at") != null) item.setCreatedAt(rs.getTimestamp("created_at").toLocalDateTime());
        if (rs.getTimestamp("updated_at") != null) item.setUpdatedAt(rs.getTimestamp("updated_at").toLocalDateTime());
        return item;
    };
}
