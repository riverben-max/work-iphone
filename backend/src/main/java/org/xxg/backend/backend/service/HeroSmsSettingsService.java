package org.xxg.backend.backend.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.xxg.backend.backend.entity.Setting;
import org.xxg.backend.backend.mapper.SettingsMapper;
import org.xxg.backend.backend.service.herosms.HeroSmsClient;
import org.xxg.backend.backend.service.herosms.HeroSmsResponse;
import org.xxg.backend.backend.util.AdvancedCryptoUtil;

import java.util.HashMap;
import java.util.Map;

@Service
public class HeroSmsSettingsService {
    private static final Logger log = LoggerFactory.getLogger(HeroSmsSettingsService.class);
    private static final String API_KEY = "hero_sms_api_key";
    private static final String SERVICE_CODE = "hero_sms_service_code";
    private static final String COUNTRY_ID = "hero_sms_country_id";
    private static final String PREFIX = "v1:";

    private final SettingsMapper settingsMapper;
    private final AdvancedCryptoUtil cryptoUtil;
    private final KeyManagerService keyManagerService;
    private final HeroSmsClient heroSmsClient;

    public HeroSmsSettingsService(SettingsMapper settingsMapper,
                                  AdvancedCryptoUtil cryptoUtil,
                                  KeyManagerService keyManagerService,
                                  HeroSmsClient heroSmsClient) {
        this.settingsMapper = settingsMapper;
        this.cryptoUtil = cryptoUtil;
        this.keyManagerService = keyManagerService;
        this.heroSmsClient = heroSmsClient;
    }

    public void saveApiKey(String apiKey) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new RuntimeException("HeroSMS API Key 不能为空");
        }
        try {
            AdvancedCryptoUtil.EncryptedResult encrypted = cryptoUtil.encrypt(apiKey.trim(), keyManagerService.getAesKey());
            settingsMapper.save(API_KEY, PREFIX + encrypted.iv + ":" + encrypted.cipherText);
        } catch (Exception e) {
            throw new RuntimeException("保存 HeroSMS API Key 失败: " + e.getMessage(), e);
        }
    }

    public void saveConfig(String serviceCode, String countryId) {
        String service = clean(serviceCode);
        String country = clean(countryId);
        if (service == null) {
            throw new RuntimeException("HeroSMS service 不能为空");
        }
        if (country == null) {
            throw new RuntimeException("HeroSMS country 不能为空");
        }
        settingsMapper.save(SERVICE_CODE, service);
        settingsMapper.save(COUNTRY_ID, country);
    }

    public String getApiKey() {
        Setting setting = settingsMapper.findByName(API_KEY);
        if (setting == null || setting.getValue() == null || setting.getValue().isBlank()) {
            return null;
        }
        String value = setting.getValue();
        if (!value.startsWith(PREFIX)) {
            log.error("HeroSMS API Key 存在未加密的历史值，已拒绝使用。请通过管理页重新保存");
            throw new RuntimeException("HeroSMS API Key 未加密存储，请重新保存");
        }
        String[] parts = value.substring(PREFIX.length()).split(":", 2);
        if (parts.length != 2) {
            throw new RuntimeException("HeroSMS API Key 格式异常，请重新保存");
        }
        try {
            return cryptoUtil.decrypt(parts[1], parts[0], keyManagerService.getAesKey());
        } catch (Exception e) {
            throw new RuntimeException("读取 HeroSMS API Key 失败: " + e.getMessage(), e);
        }
    }

    public String getServiceCode() {
        Setting setting = settingsMapper.findByName(SERVICE_CODE);
        return setting == null ? "" : cleanAllowEmpty(setting.getValue());
    }

    public String getCountryId() {
        Setting setting = settingsMapper.findByName(COUNTRY_ID);
        return setting == null ? "" : cleanAllowEmpty(setting.getValue());
    }

    public Map<String, Object> getSettings(boolean includeBalance) {
        Map<String, Object> result = new HashMap<>();
        String apiKey = null;
        try {
            apiKey = getApiKey();
        } catch (RuntimeException e) {
            result.put("warning", e.getMessage());
        }
        result.put("configured", apiKey != null && !apiKey.isBlank());
        result.put("maskedApiKey", mask(apiKey));
        result.put("serviceCode", getServiceCode());
        result.put("countryId", getCountryId());
        if (includeBalance && apiKey != null && !apiKey.isBlank()) {
            try {
                HeroSmsResponse balance = heroSmsClient.getBalance(apiKey);
                if (balance.getType() == HeroSmsResponse.Type.SUCCESS) {
                    result.put("balance", balance.getBalance());
                    result.put("balanceRaw", balance.getRaw());
                } else {
                    result.put("balanceRaw", "");
                    result.put("balanceError", balance.getRaw());
                    result.put("balanceErrorCode", balance.getErrorCode());
                }
            } catch (Exception e) {
                result.put("balanceRaw", "");
                result.put("balanceError", e.getMessage());
            }
        }
        return result;
    }

    private String mask(String value) {
        if (value == null || value.isBlank()) return "";
        String suffix = value.length() > 4 ? value.substring(value.length() - 4) : value;
        return "****" + suffix;
    }

    private String clean(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String cleanAllowEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}
