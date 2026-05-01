package org.xxg.backend.backend.util;

import org.springframework.stereotype.Component;
import org.xxg.backend.backend.service.KeyManagerService;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

@Component
public class PhoneSmsTokenUtil {
    private final KeyManagerService keyManagerService;
    private final SecureRandom secureRandom = new SecureRandom();

    public PhoneSmsTokenUtil(KeyManagerService keyManagerService) {
        this.keyManagerService = keyManagerService;
    }

    public String generateToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public String hashToken(String token) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(keyManagerService.getSmsTokenKey().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal(token.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (Exception e) {
            throw new RuntimeException("Failed to hash SMS token", e);
        }
    }
}
