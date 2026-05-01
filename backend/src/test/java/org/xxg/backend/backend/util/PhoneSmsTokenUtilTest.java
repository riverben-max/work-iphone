package org.xxg.backend.backend.util;

import org.junit.jupiter.api.Test;
import org.xxg.backend.backend.service.KeyManagerService;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PhoneSmsTokenUtilTest {
    @Test
    void hashTokenDoesNotExposePlainTokenAndIsStable() {
        KeyManagerService keyManagerService = mock(KeyManagerService.class);
        // SMS Token HMAC 已切换到独立密钥，不再复用 pepper
        when(keyManagerService.getSmsTokenKey()).thenReturn("test-sms-token-key");
        PhoneSmsTokenUtil util = new PhoneSmsTokenUtil(keyManagerService);

        String hash = util.hashToken("plain-token");

        assertNotEquals("plain-token", hash);
        assertEquals(hash, util.hashToken("plain-token"));
        assertNotEquals(hash, util.hashToken("wrong-token"));
    }
}
