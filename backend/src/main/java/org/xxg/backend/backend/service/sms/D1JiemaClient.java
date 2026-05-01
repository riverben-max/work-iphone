package org.xxg.backend.backend.service.sms;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

@Component
public class D1JiemaClient implements SmsProviderClient {
    private final String baseUrl;
    private final RestTemplate restTemplate;
    private final int getPhoneMaxAttempts;

    public D1JiemaClient(
            @Value("${d1jiema.base-url:http://api.d1jiema.com/zc/data.php}") String baseUrl,
            @Value("${d1jiema.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${d1jiema.read-timeout-ms:5000}") int readTimeoutMs,
            @Value("${d1jiema.get-phone-max-attempts:2}") int getPhoneMaxAttempts) {
        this.baseUrl = baseUrl;
        this.getPhoneMaxAttempts = Math.max(1, getPhoneMaxAttempts);
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeoutMs);
        factory.setReadTimeout(readTimeoutMs);
        this.restTemplate = new RestTemplate(factory);
    }

    @Override
    public ProviderResponse getPhone(String apiToken, String phone) {
        Exception lastError = null;
        for (int attempt = 1; attempt <= getPhoneMaxAttempts; attempt++) {
            try {
                String raw = request("getPhone", apiToken, phone, null);
                return parseGeneric(raw, phone);
            } catch (Exception e) {
                lastError = e;
                if (!isTransientTimeout(e) || attempt == getPhoneMaxAttempts) {
                    break;
                }
            }
        }
        return ProviderResponse.error("d1jiema getPhone 请求超时，请稍后重试: " + safeMessage(lastError));
    }

    @Override
    public ProviderResponse getMsg(String apiToken, String phone, String keyword) {
        try {
            String raw = request("getMsg", apiToken, phone, keyword);
            return parseMessage(raw);
        } catch (Exception e) {
            if (isTransientTimeout(e)) {
                return ProviderResponse.pending("d1jiema getMsg 临时超时，继续等待: " + safeMessage(e));
            }
            throw e;
        }
    }

    @Override
    public ProviderResponse release(String apiToken, String phone) {
        String raw = request("release", apiToken, phone, null);
        return parseGeneric(raw, phone);
    }

    private String request(String action, String apiToken, String phone, String keyword) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromHttpUrl(baseUrl)
                .queryParam("code", action)
                .queryParam("token", apiToken)
                .queryParam("phone", phone);
        if (keyword != null && !keyword.isEmpty()) {
            builder.queryParam("keyWord", keyword);
        }
        return restTemplate.getForObject(builder.build().encode().toUri(), String.class);
    }

    private boolean isTransientTimeout(Exception e) {
        if (e instanceof ResourceAccessException) {
            return true;
        }
        String message = safeMessage(e).toLowerCase();
        return message.contains("timed out") || message.contains("timeout") || message.contains("read timed out");
    }

    private String safeMessage(Exception e) {
        if (e == null || e.getMessage() == null || e.getMessage().isBlank()) {
            return "unknown";
        }
        return e.getMessage();
    }

    int getPhoneMaxAttempts() {
        return getPhoneMaxAttempts;
    }

    public static ProviderResponse parseMessage(String raw) {
        if (raw == null || raw.isBlank()) {
            return ProviderResponse.error("");
        }
        String normalized = raw.trim();
        if (normalized.contains("尚未收到") || normalized.equalsIgnoreCase("null") || normalized.equals("0")) {
            return ProviderResponse.pending(normalized);
        }
        if (normalized.toUpperCase().contains("ERROR") || normalized.contains("失败") || normalized.contains("无效")) {
            return ProviderResponse.error(normalized);
        }
        return ProviderResponse.success(normalized, normalized);
    }

    public static ProviderResponse parseGeneric(String raw, String expectedPhone) {
        if (raw == null || raw.isBlank()) {
            return ProviderResponse.error("");
        }
        String normalized = raw.trim();
        if (normalized.toUpperCase().contains("ERROR") || normalized.contains("失败") || normalized.contains("无效")) {
            return ProviderResponse.error(normalized);
        }
        if (expectedPhone != null && !expectedPhone.isEmpty() && normalized.contains(expectedPhone)) {
            return ProviderResponse.success(normalized, normalized);
        }
        return ProviderResponse.success(normalized, normalized);
    }
}
