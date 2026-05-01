package org.xxg.backend.backend.mapper;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;
import org.xxg.backend.backend.entity.SmsAttempt;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Repository
public class SmsAttemptMapper {
    private final JdbcTemplate jdbcTemplate;

    public SmsAttemptMapper(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Long insert(Long bindingId, String ipAddress) {
        String sql = "INSERT INTO sms_attempts (binding_id, status, ip_address, started_at) VALUES (?, 'queued', ?, ?)";
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, bindingId);
            ps.setString(2, ipAddress);
            ps.setTimestamp(3, Timestamp.valueOf(LocalDateTime.now()));
            return ps;
        }, keyHolder);
        return keyHolder.getKey().longValue();
    }

    public SmsAttempt findById(Long id) {
        try {
            return jdbcTemplate.queryForObject("SELECT * FROM sms_attempts WHERE id = ?", rowMapper, id);
        } catch (EmptyResultDataAccessException e) {
            return null;
        }
    }

    public void markReceiving(Long id) {
        jdbcTemplate.update("UPDATE sms_attempts SET status = 'receiving' WHERE id = ?", id);
    }

    public void updatePollCount(Long id, int count) {
        jdbcTemplate.update("UPDATE sms_attempts SET poll_count = ? WHERE id = ?", count, id);
    }

    public void finishSuccess(Long id, String smsContent, int pollCount, String releaseResult) {
        jdbcTemplate.update("UPDATE sms_attempts SET status = 'success', sms_content = ?, poll_count = ?, release_result = ?, finished_at = ? WHERE id = ?",
                smsContent, pollCount, releaseResult, Timestamp.valueOf(LocalDateTime.now()), id);
    }

    public void finishFailure(Long id, String status, String errorMsg, int pollCount, String releaseResult) {
        jdbcTemplate.update("UPDATE sms_attempts SET status = ?, error_msg = ?, poll_count = ?, release_result = ?, finished_at = ? WHERE id = ?",
                status, errorMsg, pollCount, releaseResult, Timestamp.valueOf(LocalDateTime.now()), id);
    }

    public List<Map<String, Object>> findRecent(int limit) {
        String sql = "SELECT a.id, a.binding_id bindingId, a.status, a.poll_count pollCount, a.error_msg errorMsg, " +
                "a.release_result releaseResult, a.started_at startedAt, a.finished_at finishedAt, p.phone, p.keyword " +
                "FROM sms_attempts a " +
                "JOIN phone_card_bindings b ON b.id = a.binding_id " +
                "JOIN phone_numbers p ON p.id = b.phone_number_id " +
                "ORDER BY a.id DESC LIMIT ?";
        return jdbcTemplate.queryForList(sql, limit);
    }

    private final RowMapper<SmsAttempt> rowMapper = (rs, rowNum) -> {
        SmsAttempt item = new SmsAttempt();
        item.setId(rs.getLong("id"));
        item.setBindingId(rs.getLong("binding_id"));
        item.setStatus(rs.getString("status"));
        item.setPollCount(rs.getInt("poll_count"));
        item.setSmsContent(rs.getString("sms_content"));
        item.setErrorMsg(rs.getString("error_msg"));
        item.setIpAddress(rs.getString("ip_address"));
        item.setReleaseResult(rs.getString("release_result"));
        if (rs.getTimestamp("started_at") != null) item.setStartedAt(rs.getTimestamp("started_at").toLocalDateTime());
        if (rs.getTimestamp("finished_at") != null) item.setFinishedAt(rs.getTimestamp("finished_at").toLocalDateTime());
        return item;
    };
}
