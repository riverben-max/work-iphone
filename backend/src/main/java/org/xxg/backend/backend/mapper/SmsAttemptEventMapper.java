package org.xxg.backend.backend.mapper;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

@Repository
public class SmsAttemptEventMapper {
    private final JdbcTemplate jdbcTemplate;

    public SmsAttemptEventMapper(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void insert(Long attemptId, String eventType, String rawResponse) {
        jdbcTemplate.update("INSERT INTO sms_attempt_events (attempt_id, event_type, raw_response) VALUES (?, ?, ?)",
                attemptId, eventType, rawResponse);
    }

    public List<Map<String, Object>> findByAttempt(Long attemptId) {
        return jdbcTemplate.queryForList(
                "SELECT id, attempt_id attemptId, event_type eventType, raw_response rawResponse, created_at createdAt " +
                        "FROM sms_attempt_events WHERE attempt_id = ? ORDER BY id ASC",
                attemptId);
    }
}
