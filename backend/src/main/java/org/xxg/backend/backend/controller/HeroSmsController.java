package org.xxg.backend.backend.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.xxg.backend.backend.dto.LoginResponse;
import org.xxg.backend.backend.service.HeroSmsService;
import org.xxg.backend.backend.service.HeroSmsSettingsService;
import org.xxg.backend.backend.service.herosms.HeroSmsPublicErrorMapper;
import org.xxg.backend.backend.service.herosms.HeroSmsPublicException;
import org.xxg.backend.backend.service.sms.SmsRateLimiter;

import java.util.Map;

@RestController
public class HeroSmsController {
    private static final Logger log = LoggerFactory.getLogger(HeroSmsController.class);
    private static final String RATE_LIMIT_IP_SCOPE = "hero-sms:ip";
    private static final String RATE_LIMIT_TOKEN_SCOPE = "hero-sms:token";

    private final HeroSmsService heroSmsService;
    private final HeroSmsSettingsService settingsService;
    private final SmsRateLimiter smsRateLimiter;
    private final HeroSmsPublicErrorMapper publicErrorMapper;
    private final boolean trustedProxyHeaders;

    public HeroSmsController(HeroSmsService heroSmsService,
                             HeroSmsSettingsService settingsService,
                             SmsRateLimiter smsRateLimiter,
                             @Value("${server.trusted-proxy-headers:false}") boolean trustedProxyHeaders) {
        this.heroSmsService = heroSmsService;
        this.settingsService = settingsService;
        this.smsRateLimiter = smsRateLimiter;
        this.publicErrorMapper = new HeroSmsPublicErrorMapper();
        this.trustedProxyHeaders = trustedProxyHeaders;
    }

    @GetMapping("/admin/hero-sms/settings")
    public LoginResponse getSettings(@RequestParam(defaultValue = "true") boolean balance) {
        try {
            return LoginResponse.success("Success", settingsService.getSettings(balance));
        } catch (Exception e) {
            log.error("查询 HeroSMS 设置失败", e);
            return LoginResponse.error(safeMessage(e, "查询失败"));
        }
    }

    @PostMapping("/admin/hero-sms/settings/api-key")
    public LoginResponse saveApiKey(@RequestBody Map<String, String> body) {
        try {
            settingsService.saveApiKey(body != null ? body.get("apiKey") : null);
            return LoginResponse.success("HeroSMS API Key 已保存", settingsService.getSettings(false));
        } catch (Exception e) {
            log.error("保存 HeroSMS API Key 失败", e);
            return LoginResponse.error(safeMessage(e, "保存失败"));
        }
    }

    @PostMapping("/admin/hero-sms/settings/config")
    public LoginResponse saveConfig(@RequestBody Map<String, String> body) {
        try {
            settingsService.saveConfig(body != null ? body.get("serviceCode") : null, body != null ? body.get("countryId") : null);
            return LoginResponse.success("HeroSMS 配置已保存", settingsService.getSettings(false));
        } catch (Exception e) {
            log.error("保存 HeroSMS 配置失败", e);
            return LoginResponse.error(safeMessage(e, "保存失败"));
        }
    }

    @PostMapping("/admin/hero-sms/links/generate")
    public LoginResponse generate(@RequestBody(required = false) Map<String, Object> body) {
        try {
            int membershipDays = intValue(body != null ? body.get("membershipDays") : null, 0);
            return LoginResponse.success("HeroSMS 卡密和接码链接生成成功", heroSmsService.generateLink(membershipDays));
        } catch (Exception e) {
            log.error("生成 HeroSMS 链接失败", e);
            return LoginResponse.error(safeMessage(e, "生成失败"));
        }
    }

    @PostMapping("/admin/hero-sms/links/import")
    public LoginResponse importPurchasedNumber(@RequestBody Map<String, Object> body) {
        try {
            int membershipDays = intValue(body != null ? body.get("membershipDays") : null, 0);
            Map<String, Object> result = heroSmsService.generateImportedLink(
                    stringValue(body != null ? body.get("activationId") : null),
                    stringValue(body != null ? body.get("phone") : null),
                    stringValue(body != null ? body.get("serviceCode") : null),
                    stringValue(body != null ? body.get("countryId") : null),
                    membershipDays,
                    stringValue(body != null ? body.get("smsCode") : null));
            return LoginResponse.success("已购买号码链接生成成功", result);
        } catch (Exception e) {
            log.error("导入 HeroSMS 已购买号码失败", e);
            return LoginResponse.error(safeMessage(e, "导入失败"));
        }
    }

    @GetMapping("/admin/hero-sms/links")
    public LoginResponse listLinks(@RequestParam(defaultValue = "50") int limit,
                                   @RequestParam(defaultValue = "0") int offset) {
        try {
            return LoginResponse.success("Success", heroSmsService.listLinks(limit, offset));
        } catch (Exception e) {
            log.error("查询 HeroSMS 链接列表失败", e);
            return LoginResponse.error(safeMessage(e, "查询失败"));
        }
    }

    @GetMapping("/admin/hero-sms/purchased-numbers")
    public LoginResponse purchasedNumbers(@RequestParam(defaultValue = "1") int page,
                                          @RequestParam(defaultValue = "100") int length) {
        try {
            return LoginResponse.success("Success", heroSmsService.listPurchasedNumbers(page, length));
        } catch (Exception e) {
            log.error("查询 HeroSMS 已购号码库失败", e);
            return LoginResponse.error(safeMessage(e, "查询失败"));
        }
    }

    @PostMapping("/admin/hero-sms/purchased-numbers/{rentId}/resend")
    public LoginResponse resendPurchasedNumber(@PathVariable String rentId,
                                               @RequestBody(required = false) Map<String, Object> body) {
        try {
            return LoginResponse.success("已请求重新发送短信",
                    heroSmsService.resendPurchasedNumber(rentId, stringValue(body != null ? body.get("status") : null)));
        } catch (Exception e) {
            log.error("HeroSMS 已购号码重新发送短信失败 rentId={}", rentId, e);
            return LoginResponse.error(safeMessage(e, "重新发送失败"));
        }
    }

    @PostMapping("/admin/hero-sms/links/{id}/revoke")
    public LoginResponse revoke(@PathVariable Long id) {
        try {
            heroSmsService.revokeLink(id);
            return LoginResponse.success("HeroSMS 链接已撤销", null);
        } catch (Exception e) {
            log.error("撤销 HeroSMS 链接失败 linkId={}", id, e);
            return LoginResponse.error(safeMessage(e, "撤销失败"));
        }
    }

    @DeleteMapping("/admin/hero-sms/links/{id}")
    public LoginResponse deleteLink(@PathVariable Long id) {
        try {
            int count = heroSmsService.deleteLink(id);
            return LoginResponse.success("HeroSMS 链接已删除", Map.of("deletedCount", count));
        } catch (Exception e) {
            log.error("删除 HeroSMS 链接失败 linkId={}", id, e);
            return LoginResponse.error(safeMessage(e, "删除失败"));
        }
    }

    @GetMapping("/admin/hero-sms/attempts")
    public LoginResponse attempts(@RequestParam(defaultValue = "50") int limit) {
        try {
            return LoginResponse.success("Success", heroSmsService.listAttempts(limit));
        } catch (Exception e) {
            log.error("查询 HeroSMS 接码记录失败", e);
            return LoginResponse.error(safeMessage(e, "查询失败"));
        }
    }

    @GetMapping("/admin/hero-sms/attempts/{id}/events")
    public LoginResponse attemptEvents(@PathVariable Long id) {
        try {
            return LoginResponse.success("Success", heroSmsService.listAttemptEvents(id));
        } catch (Exception e) {
            log.error("查询 HeroSMS 日志失败 attemptId={}", id, e);
            return LoginResponse.error(safeMessage(e, "查询失败"));
        }
    }

    @GetMapping("/admin/hero-sms/stats")
    public LoginResponse stats() {
        try {
            return LoginResponse.success("Success", heroSmsService.stats());
        } catch (Exception e) {
            log.error("查询 HeroSMS 统计失败", e);
            return LoginResponse.error(safeMessage(e, "查询失败"));
        }
    }

    @GetMapping("/admin/hero-sms/countries")
    public LoginResponse countries(@RequestParam(required = false) String serviceCode) {
        try {
            return LoginResponse.success("Success", heroSmsService.listCountries(serviceCode));
        } catch (Exception e) {
            log.error("查询 HeroSMS 国家列表失败 service={}", serviceCode, e);
            return LoginResponse.error(safeMessage(e, "查询失败"));
        }
    }

    @GetMapping("/hero-sms/{token}/info")
    public ResponseEntity<Map<String, Object>> linkInfo(@PathVariable String token) {
        try {
            return ResponseEntity.ok(heroSmsService.getLinkInfo(token));
        } catch (Exception e) {
            log.warn("查询 HeroSMS 链接失败 reason={}", e.getMessage());
            return ResponseEntity.badRequest().body(publicErrorMapper.genericError(e, "链接无效"));
        }
    }

    @PostMapping("/hero-sms/{token}/start")
    public ResponseEntity<Map<String, Object>> start(@PathVariable String token, HttpServletRequest request) {
        String clientIp = resolveClientIp(request);
        if (!tryAcquireSmsRequest(RATE_LIMIT_IP_SCOPE, clientIp) || !tryAcquireSmsRequest(RATE_LIMIT_TOKEN_SCOPE, token)) {
            log.warn("HeroSMS 接码请求触发限流 ip={} tokenSuffix={}", clientIp, tokenSuffix(token));
            return ResponseEntity.status(429).body(Map.of("success", false, "message", "请求过于频繁，请稍后再试"));
        }
        try {
            return ResponseEntity.ok(heroSmsService.startAttempt(token, clientIp));
        } catch (Exception e) {
            if (isExpectedPublicError(e)) {
                log.warn("开始 HeroSMS 接码失败 ip={} tokenSuffix={} error={}", clientIp, tokenSuffix(token), publicErrorCode(e));
            } else {
                log.warn("开始 HeroSMS 接码失败 ip={}", clientIp, e);
            }
            return ResponseEntity.badRequest().body(publicErrorMapper.startError(e));
        }
    }

    @GetMapping("/hero-sms/{token}/attempts/{attemptId}")
    public ResponseEntity<Map<String, Object>> attemptStatus(@PathVariable String token, @PathVariable Long attemptId) {
        try {
            return ResponseEntity.ok(heroSmsService.getAttemptStatus(token, attemptId));
        } catch (Exception e) {
            log.warn("查询 HeroSMS 状态失败 reason={}", e.getMessage());
            return ResponseEntity.badRequest().body(publicErrorMapper.genericError(e, "查询失败"));
        }
    }

    boolean tryAcquireSmsRequest(String scope, String value) {
        return smsRateLimiter == null || smsRateLimiter.tryAcquire(scope, value);
    }

    String resolveClientIp(HttpServletRequest request) {
        if (trustedProxyHeaders) {
            String ip = request.getHeader("X-Forwarded-For");
            if (ip != null && !ip.isBlank()) {
                int comma = ip.indexOf(',');
                return (comma > 0 ? ip.substring(0, comma) : ip).trim();
            }
            ip = request.getHeader("X-Real-IP");
            if (ip != null && !ip.isBlank()) {
                return ip.trim();
            }
        }
        return request.getRemoteAddr();
    }

    private String tokenSuffix(String token) {
        if (token == null || token.length() <= 8) {
            return token == null ? "" : token;
        }
        return token.substring(token.length() - 8);
    }

    private String safeMessage(Exception e, String fallback) {
        String msg = e.getMessage();
        return (msg == null || msg.isBlank()) ? fallback : msg;
    }

    private boolean isExpectedPublicError(Exception e) {
        if (e instanceof HeroSmsPublicException) {
            return true;
        }
        String message = e.getMessage();
        return message != null && (message.startsWith("HeroSMS 链接") || message.startsWith("HeroSMS 接码任务"));
    }

    private String publicErrorCode(Exception e) {
        if (e instanceof HeroSmsPublicException publicException) {
            return publicException.getErrorCode();
        }
        return "PUBLIC_REQUEST_ERROR";
    }

    private int intValue(Object value, int fallback) {
        if (value == null) return fallback;
        try {
            return Integer.parseInt(value.toString());
        } catch (Exception e) {
            return fallback;
        }
    }

    private String stringValue(Object value) {
        return value == null ? "" : value.toString().trim();
    }
}
