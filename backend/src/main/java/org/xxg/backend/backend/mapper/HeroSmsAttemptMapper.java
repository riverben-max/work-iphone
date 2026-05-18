package org.xxg.backend.backend.mapper;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;
import org.xxg.backend.backend.entity.HeroSmsAttempt;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Repository
public class HeroSmsAttemptMapper {
    private static final int ERROR_MSG_MAX_LENGTH = 500;
    private static final int ERROR_CODE_MAX_LENGTH = 64;
    private static final int SMS_CODE_MAX_LENGTH = 64;
    private static final int FINISH_RESULT_MAX_LENGTH = 500;

    private final JdbcTemplate jdbcTemplate;

    public HeroSmsAttemptMapper(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Long insert(Long linkId, String serviceCode, String countryId, String ipAddress) {
        String sql = "INSERT INTO hero_sms_attempts (link_id, service_code, country_id, status, provider_order_type, ip_address, started_at) VALUES (?, ?, ?, 'queued', 'rent', ?, ?)";
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, linkId);
            ps.setString(2, serviceCode);
            ps.setString(3, countryId);
            ps.setString(4, ipAddress);
            ps.setTimestamp(5, Timestamp.valueOf(LocalDateTime.now()));
            return ps;
        }, keyHolder);
        return keyHolder.getKey().longValue();
    }

    public HeroSmsAttempt findById(Long id) {
        try {
            return jdbcTemplate.queryForObject("SELECT * FROM hero_sms_attempts WHERE id = ?", rowMapper, id);
        } catch (EmptyResultDataAccessException e) {
            return null;
        }
    }

    public void markReceiving(Long id, String activationId, String phone) {
        jdbcTemplate.update("UPDATE hero_sms_attempts SET status = 'receiving', activation_id = ?, provider_order_type = 'activation', provider_order_id = ?, phone = ? WHERE id = ?",
                activationId, activationId, phone, id);
    }

    public void markRentReceiving(Long id, String rentId, String phone, LocalDateTime rentExpiresAt) {
        jdbcTemplate.update("UPDATE hero_sms_attempts SET status = 'receiving', activation_id = ?, provider_order_type = 'rent', provider_order_id = ?, phone = ?, rent_expires_at = ? WHERE id = ?",
                rentId, rentId, phone, rentExpiresAt == null ? null : Timestamp.valueOf(rentExpiresAt), id);
    }

    public void updatePollCount(Long id, int count) {
        jdbcTemplate.update("UPDATE hero_sms_attempts SET poll_count = ? WHERE id = ?", count, id);
    }

    public void markIgnoredSmsCode(Long id, String smsCode) {
        jdbcTemplate.update("UPDATE hero_sms_attempts SET ignored_sms_code = ? WHERE id = ?",
                trimForColumn(smsCode, SMS_CODE_MAX_LENGTH), id);
    }

    public void finishSuccess(Long id, String smsCode, String smsContent, int pollCount, String finishResult, int firstSmsSeconds) {
        jdbcTemplate.update("UPDATE hero_sms_attempts SET status = 'success', sms_code = ?, sms_content = ?, poll_count = ?, finish_result = ?, first_sms_seconds = ?, finished_at = ? WHERE id = ?",
                trimForColumn(smsCode, SMS_CODE_MAX_LENGTH), smsContent, pollCount, trimForColumn(finishResult, FINISH_RESULT_MAX_LENGTH),
                firstSmsSeconds, Timestamp.valueOf(LocalDateTime.now()), id);
    }

    public void finishFailure(Long id, String status, String errorMsg, String errorCode, int pollCount, String finishResult) {
        jdbcTemplate.update("UPDATE hero_sms_attempts SET status = ?, error_msg = ?, error_code = ?, poll_count = ?, finish_result = ?, finished_at = ? WHERE id = ?",
                status, trimForColumn(errorMsg, ERROR_MSG_MAX_LENGTH), trimForColumn(errorCode, ERROR_CODE_MAX_LENGTH),
                pollCount, trimForColumn(finishResult, FINISH_RESULT_MAX_LENGTH), Timestamp.valueOf(LocalDateTime.now()), id);
    }

    public int forceFinishFailureIfActive(Long id, String status, String errorMsg, String errorCode, int pollCount, String finishResult) {
        return jdbcTemplate.update(
                "UPDATE hero_sms_attempts SET status = ?, error_msg = ?, error_code = ?, poll_count = ?, finish_result = ?, finished_at = ? " +
                        "WHERE id = ? AND status NOT IN ('success','error','timeout')",
                status, trimForColumn(errorMsg, ERROR_MSG_MAX_LENGTH), trimForColumn(errorCode, ERROR_CODE_MAX_LENGTH),
                pollCount, trimForColumn(finishResult, FINISH_RESULT_MAX_LENGTH), Timestamp.valueOf(LocalDateTime.now()), id);
    }

    private String trimForColumn(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        if (maxLength <= 3) {
            return value.substring(0, maxLength);
        }
        return value.substring(0, maxLength - 3) + "...";
    }

    public List<Map<String, Object>> findRecent(int limit) {
        String sql = "SELECT a.id, a.link_id linkId, a.activation_id activationId, a.provider_order_type providerOrderType, " +
                "a.provider_order_id providerOrderId, a.phone, a.service_code serviceCode, " +
                "a.country_id countryId, a.status, a.poll_count pollCount, a.sms_code smsCode, a.error_msg errorMsg, " +
                "a.error_code errorCode, a.finish_result finishResult, a.first_sms_seconds firstSmsSeconds, a.rent_expires_at rentExpiresAt, " +
                "a.started_at startedAt, a.finished_at finishedAt, l.token_suffix tokenSuffix " +
                "FROM hero_sms_attempts a " +
                "JOIN hero_sms_links l ON l.id = a.link_id " +
                "ORDER BY a.id DESC LIMIT ?";
        return jdbcTemplate.queryForList(sql, limit);
    }

    public Map<String, Object> stats() {
        return jdbcTemplate.queryForMap(
                "SELECT COUNT(*) totalAttempts, " +
                        "SUM(status='success') successAttempts, " +
                        "SUM(status='timeout') timeoutAttempts, " +
                        "SUM(status='error') errorAttempts, " +
                        "COALESCE(AVG(CASE WHEN status='success' THEN first_sms_seconds END),0) avgSmsSeconds, " +
                        "SUM(error_code IN ('NO_BALANCE','BAD_KEY','BANNED','CHANNELS_LIMIT','1020','400')) providerErrorCount " +
                        "FROM hero_sms_attempts");
    }

    public List<HeroSmsAttempt> findStaleReceivingActivationAttempts(LocalDateTime startedBefore, int limit) {
        return jdbcTemplate.query(
                "SELECT * FROM hero_sms_attempts " +
                        "WHERE status = 'receiving' AND provider_order_type = 'activation' AND started_at < ? " +
                        "ORDER BY started_at ASC LIMIT ?",
                rowMapper,
                Timestamp.valueOf(startedBefore),
                Math.max(1, limit));
    }

    private final RowMapper<HeroSmsAttempt> rowMapper = (rs, rowNum) -> {
        HeroSmsAttempt item = new HeroSmsAttempt();
        item.setId(rs.getLong("id"));
        item.setLinkId(rs.getLong("link_id"));
        item.setActivationId(rs.getString("activation_id"));
        item.setProviderOrderType(rs.getString("provider_order_type"));
        item.setProviderOrderId(rs.getString("provider_order_id"));
        item.setPhone(rs.getString("phone"));
        item.setServiceCode(rs.getString("service_code"));
        item.setCountryId(rs.getString("country_id"));
        item.setStatus(rs.getString("status"));
        item.setPollCount(rs.getInt("poll_count"));
        item.setSmsCode(rs.getString("sms_code"));
        item.setSmsContent(rs.getString("sms_content"));
        item.setIgnoredSmsCode(readOptionalString(rs, "ignored_sms_code"));
        item.setErrorMsg(rs.getString("error_msg"));
        item.setErrorCode(rs.getString("error_code"));
        item.setIpAddress(rs.getString("ip_address"));
        item.setFinishResult(rs.getString("finish_result"));
        int firstSmsSeconds = rs.getInt("first_sms_seconds");
        if (!rs.wasNull()) item.setFirstSmsSeconds(firstSmsSeconds);
        if (rs.getTimestamp("rent_expires_at") != null) item.setRentExpiresAt(rs.getTimestamp("rent_expires_at").toLocalDateTime());
        if (rs.getTimestamp("started_at") != null) item.setStartedAt(rs.getTimestamp("started_at").toLocalDateTime());
        if (rs.getTimestamp("finished_at") != null) item.setFinishedAt(rs.getTimestamp("finished_at").toLocalDateTime());
        return item;
    };

    private String readOptionalString(java.sql.ResultSet rs, String column) {
        try {
            return rs.getString(column);
        } catch (Exception e) {
            return null;
        }
    }
}
