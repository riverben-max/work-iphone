package org.xxg.backend.backend.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.xxg.backend.backend.dto.LoginResponse;
import org.xxg.backend.backend.service.PhoneSmsService;
import org.xxg.backend.backend.service.PhoneSmsSettingsService;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@RestController
public class PhoneSmsController {
    private static final Logger log = LoggerFactory.getLogger(PhoneSmsController.class);
    private static final int SMS_MAX_REQUESTS_PER_MINUTE = 5;

    private final PhoneSmsService phoneSmsService;
    private final PhoneSmsSettingsService settingsService;
    private final ConcurrentHashMap<String, AtomicInteger> smsRateCounters = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> smsRateResetAt = new ConcurrentHashMap<>();

    public PhoneSmsController(PhoneSmsService phoneSmsService,
                              PhoneSmsSettingsService settingsService) {
        this.phoneSmsService = phoneSmsService;
        this.settingsService = settingsService;
    }

    @PostMapping("/admin/phone-sms/phones/import")
    public LoginResponse importPhones(@RequestBody Object body) {
        try {
            phoneSmsService.importPhones(parseImportBody(body));
            return LoginResponse.success("手机号导入成功", null);
        } catch (Exception e) {
            log.error("导入手机号失败", e);
            return LoginResponse.error(safeMessage(e, "导入失败"));
        }
    }

    @GetMapping("/admin/phone-sms/phones")
    public LoginResponse listPhones(@RequestParam(required = false) String status) {
        try {
            return LoginResponse.success("Success", phoneSmsService.listPhones(status));
        } catch (Exception e) {
            log.error("查询手机号列表失败", e);
            return LoginResponse.error(safeMessage(e, "查询失败"));
        }
    }

    @PostMapping("/admin/phone-sms/phones/{id}/generate")
    public LoginResponse generate(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        try {
            int membershipDays = intValue(body != null ? body.get("membershipDays") : null, 0);
            return LoginResponse.success("卡密和接码链接生成成功", phoneSmsService.generateBinding(id, membershipDays));
        } catch (Exception e) {
            log.error("生成卡密失败 phoneId={}", id, e);
            return LoginResponse.error(safeMessage(e, "生成失败"));
        }
    }

    @PostMapping("/admin/phone-sms/phones/{id}/clear-cooldown")
    public LoginResponse clearCooldown(@PathVariable Long id) {
        try {
            phoneSmsService.clearCooldown(id);
            return LoginResponse.success("手机号冷却已解除", null);
        } catch (Exception e) {
            log.error("解除手机号冷却失败 phoneId={}", id, e);
            return LoginResponse.error(safeMessage(e, "解除冷却失败"));
        }
    }

    @DeleteMapping("/admin/phone-sms/phones/consumed")
    public LoginResponse cleanupConsumedPhones() {
        try {
            int count = phoneSmsService.cleanupConsumedPhones();
            return LoginResponse.success("已清理 " + count + " 个已用完手机号", Map.of("deletedCount", count));
        } catch (Exception e) {
            log.error("清理已用完手机号失败", e);
            return LoginResponse.error(safeMessage(e, "清理失败"));
        }
    }

    @DeleteMapping("/admin/phone-sms/phones/{id}")
    public LoginResponse deletePhone(@PathVariable Long id) {
        try {
            int count = phoneSmsService.deletePhone(id);
            return LoginResponse.success("手机号已删除", Map.of("deletedCount", count));
        } catch (Exception e) {
            log.error("删除手机号失败 phoneId={}", id, e);
            return LoginResponse.error(safeMessage(e, "删除失败"));
        }
    }

    @GetMapping("/admin/phone-sms/bindings")
    public LoginResponse listBindings(@RequestParam(defaultValue = "50") int limit,
                                      @RequestParam(defaultValue = "0") int offset) {
        try {
            return LoginResponse.success("Success", phoneSmsService.listBindings(limit, offset));
        } catch (Exception e) {
            log.error("查询绑定列表失败", e);
            return LoginResponse.error(safeMessage(e, "查询失败"));
        }
    }

    @PostMapping("/admin/phone-sms/bindings/{id}/revoke")
    public LoginResponse revoke(@PathVariable Long id) {
        try {
            phoneSmsService.revokeBinding(id);
            return LoginResponse.success("绑定已撤销", null);
        } catch (Exception e) {
            log.error("撤销绑定失败 bindingId={}", id, e);
            return LoginResponse.error(safeMessage(e, "撤销失败"));
        }
    }

    @DeleteMapping("/admin/phone-sms/bindings/{id}")
    public LoginResponse deleteBinding(@PathVariable Long id) {
        try {
            int count = phoneSmsService.deleteBinding(id);
            return LoginResponse.success("绑定记录已删除", Map.of("deletedCount", count));
        } catch (Exception e) {
            log.error("删除绑定记录失败 bindingId={}", id, e);
            return LoginResponse.error(safeMessage(e, "删除失败"));
        }
    }

    @DeleteMapping("/admin/phone-sms/bindings/terminal")
    public LoginResponse cleanupTerminalBindings() {
        try {
            int count = phoneSmsService.cleanupTerminalBindings();
            return LoginResponse.success("已清理 " + count + " 条终态绑定记录", Map.of("deletedCount", count));
        } catch (Exception e) {
            log.error("清理终态绑定记录失败", e);
            return LoginResponse.error(safeMessage(e, "清理失败"));
        }
    }

    @GetMapping("/admin/phone-sms/attempts")
    public LoginResponse attempts(@RequestParam(defaultValue = "50") int limit) {
        try {
            return LoginResponse.success("Success", phoneSmsService.listAttempts(limit));
        } catch (Exception e) {
            log.error("查询接码记录失败", e);
            return LoginResponse.error(safeMessage(e, "查询失败"));
        }
    }

    @GetMapping("/admin/phone-sms/attempts/{id}/events")
    public LoginResponse attemptEvents(@PathVariable Long id) {
        try {
            return LoginResponse.success("Success", phoneSmsService.listAttemptEvents(id));
        } catch (Exception e) {
            log.error("查询接码日志失败 attemptId={}", id, e);
            return LoginResponse.error(safeMessage(e, "查询失败"));
        }
    }

    @PostMapping("/admin/phone-sms/phones/{id}/test-provider")
    public LoginResponse testProvider(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        try {
            String keyword = null;
            if (body != null && body.containsKey("keyword")) {
                keyword = stringValueAllowEmpty(body.get("keyword"));
            }
            return LoginResponse.success("d1jiema 接口测试完成", phoneSmsService.testProvider(id, keyword));
        } catch (Exception e) {
            log.error("测试 d1jiema 接口失败 phoneId={}", id, e);
            return LoginResponse.error(safeMessage(e, "测试失败"));
        }
    }

    @GetMapping("/admin/phone-sms/stats")
    public LoginResponse stats() {
        try {
            return LoginResponse.success("Success", phoneSmsService.stats());
        } catch (Exception e) {
            log.error("查询统计失败", e);
            return LoginResponse.error(safeMessage(e, "查询失败"));
        }
    }

    @GetMapping("/admin/phone-sms/settings")
    public LoginResponse getSettings() {
        try {
            return LoginResponse.success("Success", settingsService.getMaskedTokenInfo());
        } catch (Exception e) {
            log.error("查询设置失败", e);
            return LoginResponse.error(safeMessage(e, "查询失败"));
        }
    }

    @PostMapping("/admin/phone-sms/settings/token")
    public LoginResponse saveToken(@RequestBody Map<String, String> body) {
        try {
            settingsService.saveToken(body != null ? body.get("token") : null);
            return LoginResponse.success("d1jiema Token 已保存", settingsService.getMaskedTokenInfo());
        } catch (Exception e) {
            log.error("保存 Token 失败", e);
            return LoginResponse.error(safeMessage(e, "保存失败"));
        }
    }

    @GetMapping("/sms/{token}/info")
    public ResponseEntity<Map<String, Object>> linkInfo(@PathVariable String token) {
        try {
            return ResponseEntity.ok(phoneSmsService.getLinkInfo(token));
        } catch (Exception e) {
            log.warn("查询接码链接失败 reason={}", e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", safeMessage(e, "链接无效")));
        }
    }

    @PostMapping("/sms/{token}/start")
    public ResponseEntity<Map<String, Object>> start(@PathVariable String token, HttpServletRequest request) {
        String clientIp = resolveClientIp(request);
        if (!tryAcquireSmsRequest(clientIp)) {
            log.warn("接码请求触发限流 ip={}", clientIp);
            return ResponseEntity.status(429).body(Map.of("success", false, "message", "请求过于频繁，请稍后再试"));
        }
        try {
            return ResponseEntity.ok(phoneSmsService.startAttempt(token, clientIp));
        } catch (Exception e) {
            log.warn("开始接码失败 ip={} reason={}", clientIp, e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", safeMessage(e, "接码失败")));
        }
    }

    @GetMapping("/sms/{token}/attempts/{attemptId}")
    public ResponseEntity<Map<String, Object>> attemptStatus(@PathVariable String token, @PathVariable Long attemptId) {
        try {
            return ResponseEntity.ok(phoneSmsService.getAttemptStatus(token, attemptId));
        } catch (Exception e) {
            log.warn("查询接码状态失败 reason={}", e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("success", false, "message", safeMessage(e, "查询失败")));
        }
    }

    private List<Map<String, String>> parseImportBody(Object body) {
        if (body == null) {
            throw new RuntimeException("导入内容不能为空");
        }
        List<Map<String, String>> result = new ArrayList<>();

        if (body instanceof List) {
            parseImportItems((List<?>) body, result);
        } else if (body instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) body;
            Object items = map.get("items");
            if (items instanceof List) {
                parseImportItems((List<?>) items, result);
            }
            Object text = map.get("text");
            if (text != null) {
                parseImportText(text.toString(), result);
            }
        } else {
            throw new RuntimeException("导入格式不正确或无有效行");
        }

        if (result.isEmpty()) {
            throw new RuntimeException("导入格式不正确或无有效行");
        }
        return result;
    }

    private void parseImportItems(List<?> items, List<Map<String, String>> result) {
        for (Object item : items) {
            if (!(item instanceof Map)) continue;
            Map<?, ?> itemMap = (Map<?, ?>) item;
            String phone = stringValue(itemMap.get("phone"));
            if (phone == null || phone.isBlank()) continue;
            Map<String, String> row = new HashMap<>();
            row.put("phone", phone);
            row.put("keyword", stringValue(itemMap.get("keyword")));
            row.put("notes", stringValue(itemMap.get("notes")));
            result.add(row);
        }
    }

    private void parseImportText(String text, List<Map<String, String>> result) {
        if (text == null || text.isBlank()) return;
        for (String line : text.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            Map<String, String> row = parseImportLine(trimmed);
            if (row != null) {
                result.add(row);
            }
        }
    }

    private Map<String, String> parseImportLine(String trimmed) {
        String[] parts;
        if (trimmed.contains(",") || trimmed.contains("，")) {
            parts = trimmed.split("[,，]", 3);
        } else {
            parts = trimmed.split("\\s+", 3);
        }
        if (parts.length < 1 || parts[0].trim().isEmpty()) {
            return null;
        }
        Map<String, String> row = new HashMap<>();
        row.put("phone", parts[0].trim());
        row.put("keyword", parts.length >= 2 ? parts[1].trim() : "");
        row.put("notes", parts.length >= 3 ? parts[2].trim() : "");
        return row;
    }

    private String stringValue(Object value) {
        if (value == null) return null;
        String trimmed = value.toString().trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String stringValueAllowEmpty(Object value) {
        return value == null ? "" : value.toString().trim();
    }

    private boolean tryAcquireSmsRequest(String clientIp) {
        if (clientIp == null || clientIp.isBlank()) {
            return true;
        }
        long currentMinute = System.currentTimeMillis() / 60000L;
        String key = clientIp + ":" + currentMinute;
        long now = System.currentTimeMillis();
        AtomicInteger counter = smsRateCounters.computeIfAbsent(key, k -> {
            smsRateResetAt.put(k, now + 70_000L);
            return new AtomicInteger(0);
        });
        Long resetAt = smsRateResetAt.get(key);
        if (resetAt != null && now > resetAt) {
            smsRateCounters.remove(key);
            smsRateResetAt.remove(key);
            return tryAcquireSmsRequest(clientIp);
        }
        return counter.incrementAndGet() <= SMS_MAX_REQUESTS_PER_MINUTE;
    }

    private String resolveClientIp(HttpServletRequest request) {
        String ip = request.getHeader("X-Forwarded-For");
        if (ip != null && !ip.isBlank()) {
            // X-Forwarded-For 可能包含多级代理，取第一个非空值
            int comma = ip.indexOf(',');
            return (comma > 0 ? ip.substring(0, comma) : ip).trim();
        }
        ip = request.getHeader("X-Real-IP");
        if (ip != null && !ip.isBlank()) {
            return ip.trim();
        }
        return request.getRemoteAddr();
    }

    private String safeMessage(Exception e, String fallback) {
        String msg = e.getMessage();
        return (msg == null || msg.isBlank()) ? fallback : msg;
    }

    private int intValue(Object value, int fallback) {
        if (value == null) return fallback;
        try {
            return Integer.parseInt(value.toString());
        } catch (Exception e) {
            return fallback;
        }
    }
}
