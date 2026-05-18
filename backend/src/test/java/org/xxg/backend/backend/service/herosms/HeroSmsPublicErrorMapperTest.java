package org.xxg.backend.backend.service.herosms;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class HeroSmsPublicErrorMapperTest {
    @Test
    void startErrorKeepsPublicProviderMessage() {
        HeroSmsPublicErrorMapper mapper = new HeroSmsPublicErrorMapper();

        Map<String, Object> body = mapper.startError(new HeroSmsPublicException("NO_BALANCE", "HeroSMS 余额不足"));

        assertEquals(false, body.get("success"));
        assertEquals("NO_BALANCE", body.get("errorCode"));
        assertEquals("HeroSMS 余额不足", body.get("message"));
    }

    @Test
    void startErrorHidesInternalDetails() {
        HeroSmsPublicErrorMapper mapper = new HeroSmsPublicErrorMapper();
        RuntimeException internal = new DataIntegrityViolationException(
                "PreparedStatementCallback; SQL [UPDATE hero_sms_attempts] Data too long");

        Map<String, Object> body = mapper.startError(internal);

        assertEquals(false, body.get("success"));
        assertEquals("INTERNAL_ERROR", body.get("errorCode"));
        assertEquals("接码失败", body.get("message"));
        String rendered = String.valueOf(body);
        assertFalse(rendered.contains("PreparedStatementCallback"));
        assertFalse(rendered.contains("hero_sms_attempts"));
        assertFalse(rendered.contains("Data too long"));
    }

    @Test
    void genericErrorUsesFallbackForInternalErrors() {
        HeroSmsPublicErrorMapper mapper = new HeroSmsPublicErrorMapper();

        Map<String, Object> body = mapper.genericError(new RuntimeException("SQL [SELECT * FROM hero_sms_links]"), "链接无效");

        assertEquals(false, body.get("success"));
        assertEquals("链接无效", body.get("message"));
        assertFalse(String.valueOf(body).contains("hero_sms_links"));
    }
}
