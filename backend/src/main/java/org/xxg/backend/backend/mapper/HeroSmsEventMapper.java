package org.xxg.backend.backend.mapper;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

@Repository
public class HeroSmsEventMapper {
    private final JdbcTemplate jdbcTemplate;

    public HeroSmsEventMapper(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void insert(Long attemptId, String eventType, String rawResponse, long durationMs) {
        jdbcTemplate.update("INSERT INTO hero_sms_events (attempt_id, event_type, raw_response, duration_ms) VALUES (?, ?, ?, ?)",
                attemptId, eventType, rawResponse, Math.max(0, durationMs));
    }

    public List<Map<String, Object>> findByAttempt(Long attemptId) {
        return jdbcTemplate.queryForList(
                "SELECT id, attempt_id attemptId, event_type eventType, raw_response rawResponse, duration_ms durationMs, created_at createdAt " +
                        "FROM hero_sms_events WHERE attempt_id = ? ORDER BY id ASC",
                attemptId);
    }
}
