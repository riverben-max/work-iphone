package org.xxg.backend.backend.service.herosms;

import org.junit.jupiter.api.Test;
import org.xxg.backend.backend.service.HeroSmsSettingsService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class HeroSmsRuntimeConfigServiceTest {
    @Test
    void requiredConfigReturnsConfiguredValues() {
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        when(settingsService.getApiKey()).thenReturn("key");
        when(settingsService.getServiceCode()).thenReturn("ot");
        when(settingsService.getCountryId()).thenReturn("16");
        HeroSmsRuntimeConfigService service = new HeroSmsRuntimeConfigService(settingsService);

        HeroSmsRuntimeConfig config = service.requiredConfig();

        assertEquals("key", config.apiKey());
        assertEquals("ot", config.serviceCode());
        assertEquals("16", config.countryId());
    }

    @Test
    void requiredConfigFailsWithExistingPublicMessages() {
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsRuntimeConfigService service = new HeroSmsRuntimeConfigService(settingsService);

        when(settingsService.getApiKey()).thenReturn("");
        assertEquals("未配置 HeroSMS API Key", assertThrows(RuntimeException.class, service::requiredConfig).getMessage());

        when(settingsService.getApiKey()).thenReturn("key");
        when(settingsService.getServiceCode()).thenReturn("");
        assertEquals("未配置 HeroSMS service", assertThrows(RuntimeException.class, service::requiredConfig).getMessage());

        when(settingsService.getServiceCode()).thenReturn("ot");
        when(settingsService.getCountryId()).thenReturn("");
        assertEquals("未配置 HeroSMS country", assertThrows(RuntimeException.class, service::requiredConfig).getMessage());
    }
}
