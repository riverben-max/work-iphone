package org.xxg.backend.backend.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.xxg.backend.backend.service.HeroSmsService;
import org.xxg.backend.backend.service.HeroSmsSettingsService;
import org.xxg.backend.backend.service.sms.SmsRateLimiter;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HeroSmsControllerTest {
    @Test
    void publicStartUsesSharedRateLimiterForIpAndToken() {
        HeroSmsService service = mock(HeroSmsService.class);
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        SmsRateLimiter rateLimiter = mock(SmsRateLimiter.class);
        HttpServletRequest request = mock(HttpServletRequest.class);
        HeroSmsController controller = new HeroSmsController(service, settingsService, rateLimiter, false);

        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        when(rateLimiter.tryAcquire("hero-sms:ip", "127.0.0.1")).thenReturn(true);
        when(rateLimiter.tryAcquire("hero-sms:token", "token")).thenReturn(false);

        ResponseEntity<Map<String, Object>> response = controller.start("token", request);

        assertEquals(429, response.getStatusCode().value());
        assertEquals(false, response.getBody().get("success"));
        verify(rateLimiter).tryAcquire("hero-sms:ip", "127.0.0.1");
        verify(rateLimiter).tryAcquire("hero-sms:token", "token");
    }

    @Test
    void publicStartSkipsTokenLimiterWhenIpLimiterRejects() {
        HeroSmsService service = mock(HeroSmsService.class);
        SmsRateLimiter rateLimiter = mock(SmsRateLimiter.class);
        HttpServletRequest request = mock(HttpServletRequest.class);
        HeroSmsController controller = new HeroSmsController(service, null, rateLimiter, false);

        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        when(rateLimiter.tryAcquire("hero-sms:ip", "127.0.0.1")).thenReturn(false);

        ResponseEntity<Map<String, Object>> response = controller.start("token", request);

        assertEquals(429, response.getStatusCode().value());
        assertFalse((Boolean) response.getBody().get("success"));
        verify(rateLimiter).tryAcquire("hero-sms:ip", "127.0.0.1");
    }

    @Test
    void publicStartDoesNotExposeSqlOrInternalExceptionDetails() {
        HeroSmsService service = mock(HeroSmsService.class);
        HttpServletRequest request = mock(HttpServletRequest.class);
        SmsRateLimiter rateLimiter = mock(SmsRateLimiter.class);
        HeroSmsController controller = new HeroSmsController(service, null, rateLimiter, false);
        String internalMessage = "PreparedStatementCallback; SQL [UPDATE hero_sms_attempts SET error_code = ?] "
                + "Data truncation: Data too long for column 'error_code' at row 1";

        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        when(rateLimiter.tryAcquire("hero-sms:ip", "127.0.0.1")).thenReturn(true);
        when(rateLimiter.tryAcquire("hero-sms:token", "token")).thenReturn(true);
        when(service.startAttempt("token", "127.0.0.1")).thenThrow(new DataIntegrityViolationException(internalMessage));

        ResponseEntity<Map<String, Object>> response = controller.start("token", request);
        Map<String, Object> body = response.getBody();

        assertEquals(400, response.getStatusCode().value());
        assertEquals(false, body.get("success"));
        assertEquals("INTERNAL_ERROR", body.get("errorCode"));
        assertEquals("接码失败", body.get("message"));
        String rendered = String.valueOf(body);
        assertFalse(rendered.contains("PreparedStatementCallback"));
        assertFalse(rendered.contains("SQL [UPDATE"));
        assertFalse(rendered.contains("hero_sms_attempts"));
        assertFalse(rendered.contains("Data truncation"));
    }

    @Test
    void publicLinkInfoDoesNotExposeSqlOrInternalExceptionDetails() {
        HeroSmsService service = mock(HeroSmsService.class);
        HeroSmsController controller = new HeroSmsController(service, null, mock(SmsRateLimiter.class), false);
        String internalMessage = "PreparedStatementCallback; SQL [SELECT * FROM hero_sms_links] "
                + "Table 'kami.hero_sms_links' doesn't exist";

        when(service.getLinkInfo("token")).thenThrow(new DataIntegrityViolationException(internalMessage));

        ResponseEntity<Map<String, Object>> response = controller.linkInfo("token");
        Map<String, Object> body = response.getBody();

        assertEquals(400, response.getStatusCode().value());
        assertEquals(false, body.get("success"));
        assertEquals("链接无效", body.get("message"));
        String rendered = String.valueOf(body);
        assertFalse(rendered.contains("PreparedStatementCallback"));
        assertFalse(rendered.contains("SQL [SELECT"));
        assertFalse(rendered.contains("hero_sms_links"));
        assertFalse(rendered.contains("doesn't exist"));
    }

    @Test
    void publicAttemptStatusDoesNotExposeSqlOrInternalExceptionDetails() {
        HeroSmsService service = mock(HeroSmsService.class);
        HeroSmsController controller = new HeroSmsController(service, null, mock(SmsRateLimiter.class), false);
        String internalMessage = "PreparedStatementCallback; SQL [UPDATE hero_sms_attempts SET status = ?] "
                + "Data truncation: Data too long for column 'error_msg'";

        when(service.getAttemptStatus("token", 30L)).thenThrow(new DataIntegrityViolationException(internalMessage));

        ResponseEntity<Map<String, Object>> response = controller.attemptStatus("token", 30L);
        Map<String, Object> body = response.getBody();

        assertEquals(400, response.getStatusCode().value());
        assertEquals(false, body.get("success"));
        assertEquals("查询失败", body.get("message"));
        String rendered = String.valueOf(body);
        assertFalse(rendered.contains("PreparedStatementCallback"));
        assertFalse(rendered.contains("SQL [UPDATE"));
        assertFalse(rendered.contains("hero_sms_attempts"));
        assertFalse(rendered.contains("Data truncation"));
    }
}
