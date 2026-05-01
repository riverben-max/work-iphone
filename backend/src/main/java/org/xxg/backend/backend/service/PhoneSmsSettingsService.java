package org.xxg.backend.backend.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.xxg.backend.backend.entity.Setting;
import org.xxg.backend.backend.mapper.SettingsMapper;
import org.xxg.backend.backend.util.AdvancedCryptoUtil;

import java.util.HashMap;
import java.util.Map;

@Service
public class PhoneSmsSettingsService {
    private static final Logger log = LoggerFactory.getLogger(PhoneSmsSettingsService.class);
    private static final String TOKEN_KEY = "d1jiema_token";
    private static final String PREFIX = "v1:";

    private final SettingsMapper settingsMapper;
    private final AdvancedCryptoUtil cryptoUtil;
    private final KeyManagerService keyManagerService;

    public PhoneSmsSettingsService(SettingsMapper settingsMapper, AdvancedCryptoUtil cryptoUtil, KeyManagerService keyManagerService) {
        this.settingsMapper = settingsMapper;
        this.cryptoUtil = cryptoUtil;
        this.keyManagerService = keyManagerService;
    }

    public void saveToken(String token) {
        if (token == null || token.isBlank()) {
            throw new RuntimeException("d1jiema Token 不能为空");
        }
        try {
            AdvancedCryptoUtil.EncryptedResult encrypted = cryptoUtil.encrypt(token.trim(), keyManagerService.getAesKey());
            settingsMapper.save(TOKEN_KEY, PREFIX + encrypted.iv + ":" + encrypted.cipherText);
        } catch (Exception e) {
            throw new RuntimeException("保存 d1jiema Token 失败: " + e.getMessage(), e);
        }
    }

    public String getToken() {
        Setting setting = settingsMapper.findByName(TOKEN_KEY);
        if (setting == null || setting.getValue() == null || setting.getValue().isBlank()) {
            return null;
        }
        String value = setting.getValue();
        if (!value.startsWith(PREFIX)) {
            // 历史明文 Token 不再静默接受，强制要求重新通过加密接口写入
            log.error("d1jiema Token 存在未加密的历史值，已拒绝使用。请通过 /admin/phone-sms/settings/token 重新保存");
            throw new RuntimeException("d1jiema Token 未加密存储，请通过设置页重新保存以触发加密");
        }
        String[] parts = value.substring(PREFIX.length()).split(":", 2);
        if (parts.length != 2) {
            log.error("d1jiema Token 格式异常: 预期 v1:iv:cipher，实际为 {}", value.substring(0, Math.min(value.length(), 16)));
            throw new RuntimeException("d1jiema Token 格式异常，请重新保存");
        }
        try {
            return cryptoUtil.decrypt(parts[1], parts[0], keyManagerService.getAesKey());
        } catch (Exception e) {
            throw new RuntimeException("读取 d1jiema Token 失败: " + e.getMessage(), e);
        }
    }

    public Map<String, Object> getMaskedTokenInfo() {
        Map<String, Object> result = new HashMap<>();
        String token;
        try {
            token = getToken();
        } catch (RuntimeException e) {
            // 历史明文或格式异常时不影响管理页加载，只展示告警状态
            result.put("configured", false);
            result.put("maskedToken", "");
            result.put("warning", e.getMessage());
            return result;
        }
        result.put("configured", token != null && !token.isBlank());
        if (token != null && !token.isBlank()) {
            String suffix = token.length() > 4 ? token.substring(token.length() - 4) : token;
            result.put("maskedToken", "****" + suffix);
        } else {
            result.put("maskedToken", "");
        }
        return result;
    }
}
