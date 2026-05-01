package org.xxg.backend.backend.service.sms;

public interface SmsProviderClient {
    ProviderResponse getPhone(String apiToken, String phone);
    ProviderResponse getMsg(String apiToken, String phone, String keyword);
    ProviderResponse release(String apiToken, String phone);
}
