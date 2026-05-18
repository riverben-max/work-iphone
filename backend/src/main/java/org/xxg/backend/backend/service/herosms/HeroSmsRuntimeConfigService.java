package org.xxg.backend.backend.service.herosms;

import org.springframework.stereotype.Component;
import org.xxg.backend.backend.service.HeroSmsSettingsService;

@Component
public class HeroSmsRuntimeConfigService {
    private final HeroSmsSettingsService settingsService;

    public HeroSmsRuntimeConfigService(HeroSmsSettingsService settingsService) {
        this.settingsService = settingsService;
    }

    public HeroSmsRuntimeConfig requiredConfig() {
        String apiKey = settingsService.getApiKey();
        if (apiKey == null || apiKey.isBlank()) {
            throw new RuntimeException("未配置 HeroSMS API Key");
        }
        String serviceCode = settingsService.getServiceCode();
        if (serviceCode.isBlank()) {
            throw new RuntimeException("未配置 HeroSMS service");
        }
        String countryId = settingsService.getCountryId();
        if (countryId.isBlank()) {
            throw new RuntimeException("未配置 HeroSMS country");
        }
        return new HeroSmsRuntimeConfig(apiKey, serviceCode, countryId);
    }
}
