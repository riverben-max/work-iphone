package org.xxg.backend.backend.service;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.xxg.backend.backend.entity.Admin;
import org.xxg.backend.backend.entity.Card;
import org.xxg.backend.backend.entity.PhoneCardBinding;
import org.xxg.backend.backend.entity.PhoneNumber;
import org.xxg.backend.backend.entity.SmsAttempt;
import org.xxg.backend.backend.mapper.AdminMapper;
import org.xxg.backend.backend.mapper.CardMapper;
import org.xxg.backend.backend.mapper.PhoneCardBindingMapper;
import org.xxg.backend.backend.mapper.PhoneNumberMapper;
import org.xxg.backend.backend.mapper.SmsAttemptEventMapper;
import org.xxg.backend.backend.mapper.SmsAttemptMapper;
import org.xxg.backend.backend.service.sms.ProviderResponse;
import org.xxg.backend.backend.service.sms.SmsProviderClient;
import org.xxg.backend.backend.util.PhoneSmsTokenUtil;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

@Service
public class PhoneSmsService {
    private static final Logger log = LoggerFactory.getLogger(PhoneSmsService.class);

    private final PhoneNumberMapper phoneNumberMapper;
    private final PhoneCardBindingMapper bindingMapper;
    private final SmsAttemptMapper attemptMapper;
    private final SmsAttemptEventMapper eventMapper;
    private final CardService cardService;
    private final CardMapper cardMapper;
    private final AdminMapper adminMapper;
    private final PhoneSmsSettingsService settingsService;
    private final SmsProviderClient smsProviderClient;
    private final PhoneSmsTokenUtil tokenUtil;
    private final int cooldownMinutes;
    private final int linkExpireDays;
    private final long receiveWindowMillis;
    private final long fastPollMillis;
    private final long fastPollWindowMillis;
    private final long slowPollMillis;
    private final TransactionTemplate transactionTemplate;
    private final ThreadPoolExecutor executor;

    public PhoneSmsService(PhoneNumberMapper phoneNumberMapper,
                           PhoneCardBindingMapper bindingMapper,
                           SmsAttemptMapper attemptMapper,
                           SmsAttemptEventMapper eventMapper,
                           CardService cardService,
                           CardMapper cardMapper,
                           AdminMapper adminMapper,
                           PhoneSmsSettingsService settingsService,
                           SmsProviderClient smsProviderClient,
                           PhoneSmsTokenUtil tokenUtil,
                           PlatformTransactionManager transactionManager,
                           @Value("${phone-sms.cooldown-minutes:3}") int cooldownMinutes,
                           @Value("${phone-sms.link-expire-days:8}") int linkExpireDays,
                           @Value("${phone-sms.receive-window-seconds:120}") int receiveWindowSeconds,
                           @Value("${phone-sms.fast-poll-seconds:2}") int fastPollSeconds,
                           @Value("${phone-sms.fast-poll-window-seconds:30}") int fastPollWindowSeconds,
                           @Value("${phone-sms.slow-poll-seconds:5}") int slowPollSeconds,
                           @Value("${phone-sms.worker-core-size:4}") int workerCoreSize,
                           @Value("${phone-sms.worker-max-size:8}") int workerMaxSize,
                           @Value("${phone-sms.worker-queue-size:100}") int workerQueueSize) {
        this.phoneNumberMapper = phoneNumberMapper;
        this.bindingMapper = bindingMapper;
        this.attemptMapper = attemptMapper;
        this.eventMapper = eventMapper;
        this.cardService = cardService;
        this.cardMapper = cardMapper;
        this.adminMapper = adminMapper;
        this.settingsService = settingsService;
        this.smsProviderClient = smsProviderClient;
        this.tokenUtil = tokenUtil;
        this.cooldownMinutes = Math.max(0, cooldownMinutes);
        this.linkExpireDays = Math.max(1, linkExpireDays);
        this.receiveWindowMillis = Math.max(30, receiveWindowSeconds) * 1000L;
        this.fastPollMillis = Math.max(1, fastPollSeconds) * 1000L;
        this.fastPollWindowMillis = Math.max(0, fastPollWindowSeconds) * 1000L;
        this.slowPollMillis = Math.max(1, slowPollSeconds) * 1000L;
        this.transactionTemplate = transactionManager == null ? null : new TransactionTemplate(transactionManager);
        int coreSize = Math.max(1, workerCoreSize);
        int maxSize = Math.max(coreSize, workerMaxSize);
        int queueSize = Math.max(1, workerQueueSize);
        this.executor = new ThreadPoolExecutor(
                coreSize,
                maxSize,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(queueSize),
                new ThreadPoolExecutor.AbortPolicy());
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }

    public void importPhones(List<Map<String, String>> phones) {
        if (phones == null || phones.isEmpty()) {
            throw new RuntimeException("导入列表不能为空");
        }
        for (Map<String, String> row : phones) {
            String phone = clean(row.get("phone"));
            String keyword = cleanAllowEmpty(row.get("keyword"));
            String notes = clean(row.get("notes"));
            if (phone == null) {
                throw new RuntimeException("phone 不能为空");
            }
            phoneNumberMapper.upsert(phone, keyword, notes);
        }
    }

    public List<PhoneNumber> listPhones(String status) {
        phoneNumberMapper.clearExpiredCooldowns();
        return phoneNumberMapper.findAll(status);
    }

    @Transactional
    public Map<String, Object> generateBinding(Long phoneNumberId, int membershipDays) {
        phoneNumberMapper.clearExpiredCooldowns();
        PhoneNumber phone = phoneNumberMapper.findById(phoneNumberId);
        if (phone == null) {
            throw new RuntimeException("手机号不存在");
        }
        if (!"available".equals(phone.getStatus()) && !"cooldown".equals(phone.getStatus())) {
            throw new RuntimeException("当前手机号状态不允许生成卡密");
        }
        if (phone.getCooldownUntil() != null && phone.getCooldownUntil().isAfter(LocalDateTime.now())) {
            throw new RuntimeException("手机号仍在冷却期，暂不可复用");
        }

        boolean reused = bindingMapper.hasAnyBinding(phoneNumberId);
        if (phoneNumberMapper.markBound(phoneNumberId, reused) != 1) {
            throw new RuntimeException("手机号状态已变化，请刷新后重试");
        }

        Admin currentAdmin = resolveCurrentAdmin();
        int days = membershipDays > 0 ? membershipDays : 0;
        List<Card> cards = cardService.createCards(1, "time", days, 0, "web", "sha1", 0,
                "admin", currentAdmin.getId(), currentAdmin.getUsername(), null);
        if (cards.isEmpty()) {
            throw new RuntimeException("卡密生成失败");
        }
        String cardKey = cards.get(0).getCardKey();
        Card persisted = cardMapper.findByCardKey(cardKey);
        if (persisted == null || persisted.getId() == null) {
            throw new RuntimeException("卡密生成后无法定位");
        }

        String token = tokenUtil.generateToken();
        String tokenHash = tokenUtil.hashToken(token);
        String suffix = token.substring(Math.max(0, token.length() - 8));
        Long bindingId = bindingMapper.insert(persisted.getId(), phoneNumberId, tokenHash, suffix, LocalDateTime.now().plusDays(linkExpireDays), days);

        Map<String, Object> result = new HashMap<>();
        result.put("bindingId", bindingId);
        result.put("phoneNumberId", phoneNumberId);
        result.put("phone", phone.getPhone());
        result.put("keyword", phone.getKeyword());
        result.put("cardId", persisted.getId());
        result.put("cardKey", cardKey);
        result.put("membershipDays", days);
        result.put("smsToken", token);
        result.put("smsPath", "/sms/" + token);
        return result;
    }

    @Transactional
    public void revokeBinding(Long bindingId) {
        PhoneCardBinding binding = bindingMapper.findById(bindingId);
        if (binding == null) {
            throw new RuntimeException("绑定不存在");
        }
        if (bindingMapper.revoke(bindingId) != 1) {
            throw new RuntimeException("当前绑定状态不允许撤销");
        }
        phoneNumberMapper.markAvailableAfterRevoke(binding.getPhoneNumberId());
    }

    public Map<String, Object> getLinkInfo(String token) {
        PhoneCardBinding binding = bindingMapper.findByTokenHash(tokenUtil.hashToken(token));
        if (binding == null) {
            throw new RuntimeException("链接不存在或已失效");
        }
        if (isExpiredReceivableBinding(binding)) {
            bindingMapper.markTerminal(binding.getId(), "expired");
            binding = bindingMapper.findById(binding.getId());
        }
        return statusResponse(binding, binding != null ? binding.getCurrentAttemptId() : null);
    }

    public Map<String, Object> startAttempt(String token, String ipAddress) {
        PhoneCardBinding binding = bindingMapper.findByTokenHash(tokenUtil.hashToken(token));
        if (binding == null) {
            throw new RuntimeException("链接不存在或已失效");
        }
        if (isExpiredReceivableBinding(binding)) {
            bindingMapper.markTerminal(binding.getId(), "expired");
            throw new RuntimeException("链接已过期");
        }
        if (!canStartAttempt(binding)) {
            return statusResponse(binding, binding.getCurrentAttemptId());
        }
        if (bindingMapper.startReceiving(binding.getId()) != 1) {
            PhoneCardBinding latest = bindingMapper.findById(binding.getId());
            return statusResponse(latest, latest != null ? latest.getCurrentAttemptId() : null);
        }

        // 三步 DB 操作必须在同一事务内：写 attempt → 关联到 binding → 标记 phone receiving
        Long attemptId = recordAttemptStart(binding.getId(), binding.getPhoneNumberId(), ipAddress);

        try {
            executor.execute(() -> runAttempt(binding.getId(), attemptId));
        } catch (RuntimeException e) {
            log.warn("接码线程池已满，binding={} attempt={}", binding.getId(), attemptId);
            attemptMapper.finishFailure(attemptId, "error", "任务队列已满，请稍后重试", 0, null);
            bindingMapper.markTerminal(binding.getId(), "error");
            markCooldownIfEnabled(binding.getPhoneNumberId());
            throw new RuntimeException("当前接码任务繁忙，请稍后重试");
        }
        return statusResponse(bindingMapper.findById(binding.getId()), attemptId);
    }

    private Long recordAttemptStart(Long bindingId, Long phoneNumberId, String ipAddress) {
        if (transactionTemplate == null) {
            // 无事务管理器（理论上不应出现）：退化为顺序执行
            Long id = attemptMapper.insert(bindingId, ipAddress);
            bindingMapper.setCurrentAttempt(bindingId, id);
            phoneNumberMapper.updateStatus(phoneNumberId, "receiving");
            return id;
        }
        return transactionTemplate.execute(status -> {
            Long id = attemptMapper.insert(bindingId, ipAddress);
            bindingMapper.setCurrentAttempt(bindingId, id);
            phoneNumberMapper.updateStatus(phoneNumberId, "receiving");
            return id;
        });
    }

    public Map<String, Object> getAttemptStatus(String token, Long attemptId) {
        PhoneCardBinding binding = bindingMapper.findByTokenHash(tokenUtil.hashToken(token));
        if (binding == null) {
            throw new RuntimeException("链接不存在或已失效");
        }
        if (binding.getCurrentAttemptId() == null || !binding.getCurrentAttemptId().equals(attemptId)) {
            throw new RuntimeException("接码任务不存在");
        }
        return statusResponse(binding, attemptId);
    }

    public Map<String, Object> listBindings(int limit, int offset) {
        int safeLimit = Math.min(Math.max(limit, 1), 200);
        int safeOffset = Math.max(offset, 0);
        Map<String, Object> result = new HashMap<>();
        result.put("items", bindingMapper.findAdminList(safeLimit, safeOffset));
        result.put("total", bindingMapper.countAll());
        result.put("limit", safeLimit);
        result.put("offset", safeOffset);
        return result;
    }

    public List<Map<String, Object>> listAttempts(int limit) {
        return attemptMapper.findRecent(limit <= 0 ? 50 : Math.min(limit, 200));
    }

    public List<Map<String, Object>> listAttemptEvents(Long attemptId) {
        if (attemptId == null) {
            throw new RuntimeException("接码任务 ID 不能为空");
        }
        return eventMapper.findByAttempt(attemptId);
    }

    public void clearCooldown(Long phoneNumberId) {
        PhoneNumber phone = phoneNumberMapper.findById(phoneNumberId);
        if (phone == null) {
            throw new RuntimeException("手机号不存在");
        }
        if (phoneNumberMapper.clearCooldown(phoneNumberId) != 1 && "cooldown".equals(phone.getStatus())) {
            throw new RuntimeException("解除冷却失败，请刷新后重试");
        }
    }

    @Transactional
    public int deletePhone(Long phoneNumberId) {
        PhoneNumber phone = phoneNumberMapper.findById(phoneNumberId);
        if (phone == null) {
            throw new RuntimeException("手机号不存在");
        }
        String status = phone.getStatus();
        if (!"consumed".equals(status) && !"available".equals(status) && !"cooldown".equals(status)) {
            throw new RuntimeException("当前手机号状态为 " + status + "，不允许删除");
        }
        return phoneNumberMapper.deleteCascade(phoneNumberId);
    }

    @Transactional
    public int cleanupConsumedPhones() {
        return phoneNumberMapper.deleteConsumedCascade();
    }

    @Transactional
    public int cleanupTerminalBindings() {
        return bindingMapper.deleteTerminalCascade();
    }

    @Transactional
    public int deleteBinding(Long bindingId) {
        PhoneCardBinding binding = bindingMapper.findById(bindingId);
        if (binding == null) {
            throw new RuntimeException("绑定不存在");
        }
        if (!isDeletableTerminalBinding(binding)) {
            throw new RuntimeException("当前绑定状态不允许删除");
        }
        return bindingMapper.deleteCascade(bindingId);
    }

    public Map<String, Object> testProvider(Long phoneNumberId, String keywordOverride) {
        PhoneNumber phone = phoneNumberMapper.findById(phoneNumberId);
        if (phone == null) {
            throw new RuntimeException("手机号不存在");
        }
        String apiToken = settingsService.getToken();
        if (apiToken == null || apiToken.isBlank()) {
            throw new RuntimeException("未配置 d1jiema Token");
        }

        String keyword = keywordOverride != null ? keywordOverride : cleanAllowEmpty(phone.getKeyword());
        Map<String, Object> result = new HashMap<>();
        result.put("phone", phone.getPhone());
        result.put("keyword", keyword);
        result.put("keywordBlank", keyword == null || keyword.isBlank());

        ProviderResponse getPhone = smsProviderClient.getPhone(apiToken, phone.getPhone());
        result.put("getPhoneType", getPhone.getType().name());
        result.put("getPhoneRaw", getPhone.getRaw());

        if (getPhone.getType() == ProviderResponse.Type.ERROR) {
            result.put("getMsgSkipped", true);
            result.put("releaseSkipped", true);
            return result;
        }

        try {
            ProviderResponse getMsg = smsProviderClient.getMsg(apiToken, phone.getPhone(), keyword);
            result.put("getMsgType", getMsg.getType().name());
            result.put("getMsgRaw", getMsg.getRaw());
            result.put("smsContent", getMsg.getContent());
        } catch (Exception e) {
            result.put("getMsgType", "ERROR");
            result.put("getMsgRaw", e.getMessage());
        }

        try {
            ProviderResponse release = smsProviderClient.release(apiToken, phone.getPhone());
            result.put("releaseType", release.getType().name());
            result.put("releaseRaw", release.getRaw());
        } catch (Exception e) {
            result.put("releaseType", "ERROR");
            result.put("releaseRaw", e.getMessage());
        }
        return result;
    }

    public Map<String, Object> stats() {
        Map<String, Object> result = new HashMap<>();
        result.putAll(phoneNumberMapper.stats());
        result.putAll(bindingMapper.stats());
        return result;
    }

    private Admin resolveCurrentAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getName() == null) {
            throw new RuntimeException("无法识别当前管理员身份");
        }
        Admin admin = adminMapper.findByUsername(auth.getName());
        if (admin == null || admin.getId() == null) {
            throw new RuntimeException("管理员账号不存在: " + auth.getName());
        }
        return admin;
    }

    private void runAttempt(Long bindingId, Long attemptId) {
        PhoneCardBinding binding = bindingMapper.findById(bindingId);
        PhoneNumber phone = binding != null ? phoneNumberMapper.findById(binding.getPhoneNumberId()) : null;
        String releaseResult = null;
        int polls = 0;
        try {
            if (binding == null || phone == null) {
                throw new RuntimeException("接码绑定数据不存在");
            }
            String apiToken = settingsService.getToken();
            if (apiToken == null || apiToken.isBlank()) {
                throw new RuntimeException("未配置 d1jiema Token");
            }
            attemptMapper.markReceiving(attemptId);
            TimedProviderResponse getPhone = timed(() -> smsProviderClient.getPhone(apiToken, phone.getPhone()));
            eventMapper.insert(attemptId, "GET_PHONE", eventPayload(getPhone, polls));
            if (getPhone.getType() == ProviderResponse.Type.ERROR) {
                String status = isProviderTimeout(getPhone.getRaw()) ? "timeout" : "error";
                finishFailure(binding, attemptId, status, "d1jiema getPhone 失败: " + getPhone.getRaw(), polls, releaseResult);
                return;
            }

            long startedAt = System.currentTimeMillis();
            long deadline = startedAt + receiveWindowMillis;
            while (System.currentTimeMillis() < deadline) {
                polls++;
                TimedProviderResponse msg = timed(() -> smsProviderClient.getMsg(apiToken, phone.getPhone(), phone.getKeyword()));
                eventMapper.insert(attemptId, "GET_MSG", eventPayload(msg, polls));
                attemptMapper.updatePollCount(attemptId, polls);
                if (msg.getType() == ProviderResponse.Type.SUCCESS) {
                    releaseResult = release(apiToken, phone.getPhone(), attemptId);
                    attemptMapper.finishSuccess(attemptId, msg.getContent(), polls, releaseResult);
                    bindingMapper.markUsed(binding.getId());
                    phoneNumberMapper.markConsumed(phone.getId());
                    return;
                }
                if (msg.getType() == ProviderResponse.Type.ERROR) {
                    releaseResult = release(apiToken, phone.getPhone(), attemptId);
                    finishFailure(binding, attemptId, "error", "d1jiema getMsg 失败: " + msg.getRaw(), polls, releaseResult);
                    return;
                }
                sleepInterval(nextPollIntervalMillis(System.currentTimeMillis() - startedAt), deadline);
            }
            releaseResult = release(apiToken, phone.getPhone(), attemptId);
            finishFailure(binding, attemptId, "timeout", (receiveWindowMillis / 1000L) + "秒内未收到短信", polls, releaseResult);
        } catch (Exception e) {
            log.error("接码任务执行失败 binding={} attempt={}", bindingId, attemptId, e);
            finishFailure(binding, attemptId, "error", e.getMessage(), polls, releaseResult);
        }
    }

    private void finishFailure(PhoneCardBinding binding, Long attemptId, String status, String message, int polls, String releaseResult) {
        try {
            attemptMapper.finishFailure(attemptId, status, message, polls, releaseResult);
        } catch (Exception ignore) {
            log.warn("更新 attempt 失败状态出错 attempt={}", attemptId, ignore);
        }
        if (binding != null) {
            try {
                bindingMapper.markTerminal(binding.getId(), status);
            } catch (Exception ignore) {
                log.warn("更新 binding 终态出错 binding={}", binding.getId(), ignore);
            }
            try {
                if (!"timeout".equals(status)) {
                    markCooldownIfEnabled(binding.getPhoneNumberId());
                } else if (safeInt(binding.getSuccessCount()) > 0 && remainingReceives(binding) > 0) {
                    phoneNumberMapper.markConsumed(binding.getPhoneNumberId());
                } else {
                    phoneNumberMapper.markAvailableAfterRevoke(binding.getPhoneNumberId());
                }
            } catch (Exception ignore) {
                log.warn("写入冷却期出错 phone={}", binding.getPhoneNumberId(), ignore);
            }
        }
    }

    private void markCooldownIfEnabled(Long phoneNumberId) {
        if (cooldownMinutes <= 0) {
            phoneNumberMapper.markAvailableAfterRevoke(phoneNumberId);
            return;
        }
        phoneNumberMapper.markCooldown(phoneNumberId, LocalDateTime.now().plusMinutes(cooldownMinutes));
    }

    private String release(String apiToken, String phone, Long attemptId) {
        try {
            ProviderResponse response = smsProviderClient.release(apiToken, phone);
            eventMapper.insert(attemptId, "RELEASE", response.getRaw());
            return response.getRaw();
        } catch (Exception e) {
            eventMapper.insert(attemptId, "RELEASE_ERROR", e.getMessage());
            return e.getMessage();
        }
    }

    private void sleepInterval(long intervalMillis, long deadlineMillis) {
        try {
            long remaining = deadlineMillis - System.currentTimeMillis();
            if (remaining > 0) {
                Thread.sleep(Math.min(intervalMillis, remaining));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("接码任务被中断");
        }
    }

    long nextPollIntervalMillis(long elapsedMillis) {
        return elapsedMillis < fastPollWindowMillis ? fastPollMillis : slowPollMillis;
    }

    private TimedProviderResponse timed(Supplier<ProviderResponse> supplier) {
        long started = System.nanoTime();
        ProviderResponse response = supplier.get();
        long durationMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
        return new TimedProviderResponse(response, durationMillis);
    }

    private String eventPayload(TimedProviderResponse response, int pollCount) {
        return "type=" + response.getType()
                + ";durationMs=" + response.durationMillis()
                + ";poll=" + pollCount
                + ";raw=" + (response.getRaw() == null ? "" : response.getRaw());
    }

    private boolean isProviderTimeout(String raw) {
        if (raw == null) return false;
        String normalized = raw.toLowerCase();
        return normalized.contains("timeout") || normalized.contains("timed out") || normalized.contains("请求超时");
    }

    private Map<String, Object> statusResponse(PhoneCardBinding binding, Long attemptId) {
        Map<String, Object> result = new HashMap<>();
        if (binding == null) {
            result.put("success", false);
            result.put("status", "missing");
            return result;
        }
        SmsAttempt attempt = attemptId != null ? attemptMapper.findById(attemptId) : null;
        int successCount = safeInt(binding.getSuccessCount());
        int maxSuccessCount = Math.max(1, safeInt(binding.getMaxSuccessCount(), 2));
        int remainingReceives = Math.max(0, maxSuccessCount - successCount);
        // success 仅表示已至少成功接过一次，receiving 是进行中而非成功
        result.put("success", successCount > 0);
        result.put("bindingStatus", binding.getStatus());
        result.put("attemptId", attemptId);
        result.put("membershipDays", binding.getMembershipDays() != null ? binding.getMembershipDays() : 0);
        result.put("successCount", successCount);
        result.put("maxSuccessCount", maxSuccessCount);
        result.put("remainingReceives", remainingReceives);
        PhoneNumber phone = phoneNumberMapper.findById(binding.getPhoneNumberId());
        if (phone != null) {
            result.put("phone", phone.getPhone());
            result.put("keyword", phone.getKeyword());
        }
        // usedAt 传给前端作为倒计时起点，避免刷新后时间漂移
        result.put("usedAt", binding.getUsedAt() != null ? binding.getUsedAt().toString() : null);
        if (attempt != null) {
            result.put("attemptStatus", attempt.getStatus());
            result.put("pollCount", attempt.getPollCount());
            result.put("smsContent", attempt.getSmsContent());
            result.put("errorMsg", attempt.getErrorMsg());
            result.put("releaseResult", attempt.getReleaseResult());
        }
        return result;
    }

    private String clean(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String cleanAllowEmpty(String value) {
        if (value == null) return "";
        return value.trim();
    }

    private boolean canStartAttempt(PhoneCardBinding binding) {
        if (binding == null) return false;
        String status = binding.getStatus();
        boolean receivableStatus = "pending".equals(status) || "timeout".equals(status) || "used".equals(status);
        return receivableStatus && remainingReceives(binding) > 0;
    }

    private boolean isExpiredReceivableBinding(PhoneCardBinding binding) {
        if (binding == null || binding.getExpiresAt() == null || !binding.getExpiresAt().isBefore(LocalDateTime.now())) {
            return false;
        }
        String status = binding.getStatus();
        return "pending".equals(status) || "timeout".equals(status) || "used".equals(status) || "receiving".equals(status);
    }

    private boolean isDeletableTerminalBinding(PhoneCardBinding binding) {
        if (binding == null || binding.getStatus() == null) {
            return false;
        }
        String status = binding.getStatus();
        if ("error".equals(status) || "timeout".equals(status) || "expired".equals(status) || "revoked".equals(status)) {
            return true;
        }
        return "used".equals(status) && remainingReceives(binding) <= 0;
    }

    private int remainingReceives(PhoneCardBinding binding) {
        int maxSuccessCount = Math.max(1, safeInt(binding.getMaxSuccessCount(), 2));
        return Math.max(0, maxSuccessCount - safeInt(binding.getSuccessCount()));
    }

    private int safeInt(Integer value) {
        return safeInt(value, 0);
    }

    private int safeInt(Integer value, int fallback) {
        return value == null ? fallback : value;
    }

    private static class TimedProviderResponse {
        private final ProviderResponse delegate;
        private final long durationMillis;

        private TimedProviderResponse(ProviderResponse delegate, long durationMillis) {
            this.delegate = delegate;
            this.durationMillis = Math.max(0, durationMillis);
        }

        private ProviderResponse.Type getType() { return delegate.getType(); }
        private String getRaw() { return delegate.getRaw(); }
        private String getContent() { return delegate.getContent(); }
        private long durationMillis() { return durationMillis; }
    }
}
