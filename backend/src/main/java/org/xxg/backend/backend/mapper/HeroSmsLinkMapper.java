package org.xxg.backend.backend.mapper;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;
import org.xxg.backend.backend.entity.HeroSmsLink;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Repository
public class HeroSmsLinkMapper {
    private final JdbcTemplate jdbcTemplate;

    public HeroSmsLinkMapper(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Long insert(Long cardId, String tokenHash, String tokenSuffix, LocalDateTime expiresAt, int membershipDays) {
        String sql = "INSERT INTO hero_sms_links (card_id, token_hash, token_suffix, status, expires_at, membership_days) " +
                "VALUES (?, ?, ?, 'pending', ?, ?)";
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, cardId);
            ps.setString(2, tokenHash);
            ps.setString(3, tokenSuffix);
            ps.setTimestamp(4, Timestamp.valueOf(expiresAt));
            ps.setInt(5, membershipDays);
            return ps;
        }, keyHolder);
        return keyHolder.getKey().longValue();
    }

    public HeroSmsLink findByTokenHash(String tokenHash) {
        try {
            return jdbcTemplate.queryForObject("SELECT * FROM hero_sms_links WHERE token_hash = ?", rowMapper, tokenHash);
        } catch (EmptyResultDataAccessException e) {
            return null;
        }
    }

    public HeroSmsLink findById(Long id) {
        try {
            return jdbcTemplate.queryForObject("SELECT * FROM hero_sms_links WHERE id = ?", rowMapper, id);
        } catch (EmptyResultDataAccessException e) {
            return null;
        }
    }

    public int startReceiving(Long id) {
        return jdbcTemplate.update("UPDATE hero_sms_links SET status = 'receiving' WHERE id = ? AND status IN ('pending','timeout') AND expires_at > NOW()", id);
    }

    public void setCurrentAttempt(Long id, Long attemptId) {
        jdbcTemplate.update("UPDATE hero_sms_links SET current_attempt_id = ? WHERE id = ?", attemptId, id);
    }

    public void markUsed(Long id) {
        jdbcTemplate.update("UPDATE hero_sms_links SET status = 'used', used_at = COALESCE(used_at, ?) WHERE id = ?",
                Timestamp.valueOf(LocalDateTime.now()), id);
    }

    public void markTerminal(Long id, String status) {
        jdbcTemplate.update("UPDATE hero_sms_links SET status = ? WHERE id = ? AND status <> 'used'", status, id);
    }

    public int revoke(Long id) {
        return jdbcTemplate.update("UPDATE hero_sms_links SET status = 'revoked', revoked_at = ? WHERE id = ? AND status = 'pending'",
                Timestamp.valueOf(LocalDateTime.now()), id);
    }

    public int deleteCascade(Long id) {
        Integer deletable = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM hero_sms_links WHERE id = ? AND status IN ('used','error','timeout','expired','revoked')",
                Integer.class,
                id);
        if (deletable == null || deletable == 0) {
            return 0;
        }
        jdbcTemplate.update(
                "DELETE e FROM hero_sms_events e " +
                        "JOIN hero_sms_attempts a ON a.id = e.attempt_id " +
                        "JOIN hero_sms_links l ON l.id = a.link_id " +
                        "WHERE a.link_id = ? AND l.status IN ('used','error','timeout','expired','revoked')",
                id);
        jdbcTemplate.update("DELETE a FROM hero_sms_attempts a JOIN hero_sms_links l ON l.id = a.link_id WHERE a.link_id = ? AND l.status IN ('used','error','timeout','expired','revoked')", id);
        return jdbcTemplate.update("DELETE FROM hero_sms_links WHERE id = ? AND status IN ('used','error','timeout','expired','revoked')", id);
    }

    public List<Map<String, Object>> findAdminList(int limit, int offset) {
        String sql = "SELECT l.id, l.card_id cardId, l.status, l.token_suffix tokenSuffix, l.current_attempt_id currentAttemptId, " +
                "l.expires_at expiresAt, l.membership_days membershipDays, l.created_at createdAt, l.used_at usedAt, c.card_key cardKey " +
                "FROM hero_sms_links l " +
                "LEFT JOIN cards c ON c.id = l.card_id " +
                "WHERE l.status <> 'revoked' " +
                "ORDER BY l.id DESC LIMIT ? OFFSET ?";
        return jdbcTemplate.queryForList(sql, limit, offset);
    }

    public int countAll() {
        Integer total = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM hero_sms_links WHERE status <> 'revoked'", Integer.class);
        return total == null ? 0 : total;
    }

    public Map<String, Object> stats() {
        return jdbcTemplate.queryForMap(
                "SELECT COUNT(*) totalLinks, " +
                        "SUM(status='pending') pendingLinks, " +
                        "SUM(status='receiving') receivingLinks, " +
                        "SUM(status='used') usedLinks, " +
                        "SUM(status='timeout') timeoutLinks, " +
                        "SUM(status='error') errorLinks, " +
                        "SUM(status='revoked') revokedLinks FROM hero_sms_links");
    }

    private final RowMapper<HeroSmsLink> rowMapper = (rs, rowNum) -> {
        HeroSmsLink item = new HeroSmsLink();
        item.setId(rs.getLong("id"));
        item.setCardId(rs.getLong("card_id"));
        item.setTokenHash(rs.getString("token_hash"));
        item.setTokenSuffix(rs.getString("token_suffix"));
        item.setStatus(rs.getString("status"));
        long attemptId = rs.getLong("current_attempt_id");
        if (!rs.wasNull()) item.setCurrentAttemptId(attemptId);
        if (rs.getTimestamp("expires_at") != null) item.setExpiresAt(rs.getTimestamp("expires_at").toLocalDateTime());
        item.setMembershipDays(rs.getInt("membership_days"));
        if (rs.getTimestamp("revoked_at") != null) item.setRevokedAt(rs.getTimestamp("revoked_at").toLocalDateTime());
        if (rs.getTimestamp("used_at") != null) item.setUsedAt(rs.getTimestamp("used_at").toLocalDateTime());
        if (rs.getTimestamp("created_at") != null) item.setCreatedAt(rs.getTimestamp("created_at").toLocalDateTime());
        if (rs.getTimestamp("updated_at") != null) item.setUpdatedAt(rs.getTimestamp("updated_at").toLocalDateTime());
        return item;
    };
}
