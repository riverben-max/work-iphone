package org.xxg.backend.backend.service.sms;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class D1JiemaClientTest {
    @Test
    void parseMessageDetectsPending() {
        ProviderResponse response = D1JiemaClient.parseMessage("尚未收到短信");

        assertEquals(ProviderResponse.Type.PENDING, response.getType());
    }

    @Test
    void parseMessageDetectsError() {
        ProviderResponse response = D1JiemaClient.parseMessage("ERROR: token invalid");

        assertEquals(ProviderResponse.Type.ERROR, response.getType());
    }

    @Test
    void parseMessageReturnsSmsContent() {
        ProviderResponse response = D1JiemaClient.parseMessage("【优酷】验证码 123456");

        assertEquals(ProviderResponse.Type.SUCCESS, response.getType());
        assertEquals("【优酷】验证码 123456", response.getContent());
    }

    @Test
    void parseGenericDetectsReleaseFailure() {
        ProviderResponse response = D1JiemaClient.parseGeneric("释放失败", "13800138000");

        assertEquals(ProviderResponse.Type.ERROR, response.getType());
    }

    @Test
    void getPhoneMaxAttemptsIsConfigurableAndClamped() {
        D1JiemaClient client = new D1JiemaClient("http://127.0.0.1/zc/data.php", 3000, 8000, 2);
        D1JiemaClient clamped = new D1JiemaClient("http://127.0.0.1/zc/data.php", 3000, 8000, 0);

        assertEquals(2, client.getPhoneMaxAttempts());
        assertEquals(1, clamped.getPhoneMaxAttempts());
    }
}
