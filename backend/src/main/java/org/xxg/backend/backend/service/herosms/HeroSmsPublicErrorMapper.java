package org.xxg.backend.backend.service.herosms;

import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class HeroSmsPublicErrorMapper {
    public Map<String, Object> startError(Exception e) {
        if (e instanceof HeroSmsPublicException publicException) {
            return Map.of(
                    "success", false,
                    "errorCode", publicException.getErrorCode(),
                    "message", publicException.getPublicMessage());
        }
        return Map.of(
                "success", false,
                "errorCode", "INTERNAL_ERROR",
                "message", "接码失败");
    }

    public Map<String, Object> genericError(Exception e, String fallback) {
        if (e instanceof HeroSmsPublicException publicException) {
            return Map.of(
                    "success", false,
                    "errorCode", publicException.getErrorCode(),
                    "message", publicException.getPublicMessage());
        }
        return Map.of("success", false, "message", fallback);
    }
}
