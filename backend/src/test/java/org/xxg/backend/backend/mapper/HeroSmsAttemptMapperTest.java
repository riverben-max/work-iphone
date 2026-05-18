package org.xxg.backend.backend.mapper;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HeroSmsAttemptMapperTest {
    @Test
    void finishFailureTrimsErrorCodeToSchemaLength() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        when(jdbcTemplate.update(anyString(), any(Object[].class))).thenReturn(1);
        HeroSmsAttemptMapper mapper = new HeroSmsAttemptMapper(jdbcTemplate);

        mapper.finishFailure(30L, "error", "message", "X".repeat(120), 1, "finish");

        ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
        verify(jdbcTemplate).update(anyString(), args.capture());
        String errorCode = (String) args.getValue()[2];
        assertTrue(errorCode.length() <= 64);
    }

    @Test
    void finishSuccessTrimsSmsCodeAndFinishResultToSchemaLengths() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        when(jdbcTemplate.update(anyString(), any(Object[].class))).thenReturn(1);
        HeroSmsAttemptMapper mapper = new HeroSmsAttemptMapper(jdbcTemplate);

        mapper.finishSuccess(30L, "9".repeat(120), "raw sms", 1, "F".repeat(700), 8);

        ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
        verify(jdbcTemplate).update(anyString(), args.capture());
        String smsCode = (String) args.getValue()[0];
        String finishResult = (String) args.getValue()[3];
        assertTrue(smsCode.length() <= 64);
        assertTrue(finishResult.length() <= 500);
    }
}
