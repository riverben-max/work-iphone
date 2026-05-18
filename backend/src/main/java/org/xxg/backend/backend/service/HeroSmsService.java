package org.xxg.backend.backend.service;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.xxg.backend.backend.entity.HeroSmsAttempt;
import org.xxg.backend.backend.entity.HeroSmsLink;
import org.xxg.backend.backend.mapper.AdminMapper;
import org.xxg.backend.backend.mapper.CardMapper;
import org.xxg.backend.backend.mapper.HeroSmsAttemptMapper;
import org.xxg.backend.backend.mapper.HeroSmsEventMapper;
import org.xxg.backend.backend.mapper.HeroSmsLinkMapper;
import org.xxg.backend.backend.service.herosms.HeroSmsAdminService;
import org.xxg.backend.backend.service.herosms.HeroSmsClient;
import org.xxg.backend.backend.service.herosms.HeroSmsLinkFactory;
import org.xxg.backend.backend.service.herosms.HeroSmsPublicException;
import org.xxg.backend.backend.service.herosms.HeroSmsResponse;
import org.xxg.backend.backend.service.herosms.HeroSmsRuntimeConfig;
import org.xxg.backend.backend.service.herosms.HeroSmsRuntimeConfigService;
import org.xxg.backend.backend.service.herosms.HeroSmsStatuses;
import org.xxg.backend.backend.service.herosms.HeroSmsThrottle;
import org.xxg.backend.backend.util.PhoneSmsTokenUtil;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class HeroSmsService {
    private static final Logger log = LoggerFactory.getLogger(HeroSmsService.class);
    private static final String MANUAL_IMPORT_IP = "manual-import";
    private static final String MANUAL_IMPORT_FINISH_RESULT = "MANUAL_IMPORT";
    private static final String PROVIDER_ORDER_RENT = "rent";
    private static final String PROVIDER_ORDER_ACTIVATION = "activation";
    private static final int ACTIVE_ACTIVATIONS_SCAN_BATCH_SIZE = 100;
    private static final int ACTIVE_ACTIVATIONS_MAX_SCAN_BATCHES = 5;
    private static final int STALE_ACTIVATION_CLEANUP_BATCH_SIZE = 100;
    private static final Pattern SMS_CODE_PATTERN = Pattern.compile("(?<!\\d)(\\d{4,8})(?!\\d)");

    private final HeroSmsLinkMapper linkMapper;
    private final HeroSmsAttemptMapper attemptMapper;
    private final HeroSmsEventMapper eventMapper;
    private final HeroSmsSettingsService settingsService;
    private final HeroSmsClient heroSmsClient;
    private final HeroSmsThrottle heroSmsThrottle;
    private final HeroSmsLinkFactory linkFactory;
    private final HeroSmsAdminService adminService;
    private final HeroSmsRuntimeConfigService runtimeConfigService;
    private final PhoneSmsTokenUtil tokenUtil;
    private final TransactionTemplate transactionTemplate;
    private final ThreadPoolExecutor executor;
    private final int linkExpireDays;
    private final int rentHours;
    private final long receiveWindowMillis;
    private final long fastPollMillis;
    private final long fastPollWindowMillis;
    private final long slowPollMillis;

    public HeroSmsService(HeroSmsLinkMapper linkMapper,
                          HeroSmsAttemptMapper attemptMapper,
                          HeroSmsEventMapper eventMapper,
                          HeroSmsSettingsService settingsService,
                          HeroSmsClient heroSmsClient,
                          HeroSmsThrottle heroSmsThrottle,
                          CardService cardService,
                          CardMapper cardMapper,
                          AdminMapper adminMapper,
                          PhoneSmsTokenUtil tokenUtil,
                          PlatformTransactionManager transactionManager,
                          @Value("${hero-sms.link-expire-days:8}") int linkExpireDays,
                          @Value("${hero-sms.rent-hours:168}") int rentHours,
                          @Value("${hero-sms.receive-window-seconds:1200}") int receiveWindowSeconds,
                          @Value("${hero-sms.fast-poll-seconds:3}") int fastPollSeconds,
                          @Value("${hero-sms.fast-poll-window-seconds:120}") int fastPollWindowSeconds,
                          @Value("${hero-sms.slow-poll-seconds:10}") int slowPollSeconds,
                          @Value("${hero-sms.worker-core-size:2}") int workerCoreSize,
                          @Value("${hero-sms.worker-max-size:4}") int workerMaxSize,
                          @Value("${hero-sms.worker-queue-size:100}") int workerQueueSize) {
        this.linkMapper = linkMapper;
        this.attemptMapper = attemptMapper;
        this.eventMapper = eventMapper;
        this.settingsService = settingsService;
        this.heroSmsClient = heroSmsClient;
        this.heroSmsThrottle = heroSmsThrottle;
        this.tokenUtil = tokenUtil;
        this.linkFactory = new HeroSmsLinkFactory(linkMapper, cardService, cardMapper, adminMapper, tokenUtil, linkExpireDays);
        this.adminService = new HeroSmsAdminService(linkMapper, attemptMapper, eventMapper);
        this.runtimeConfigService = new HeroSmsRuntimeConfigService(settingsService);
        this.transactionTemplate = transactionManager == null ? null : new TransactionTemplate(transactionManager);
        this.linkExpireDays = Math.max(1, linkExpireDays);
        this.rentHours = Math.max(24, rentHours);
        this.receiveWindowMillis = Math.max(60, receiveWindowSeconds) * 1000L;
        this.fastPollMillis = Math.max(1, fastPollSeconds) * 1000L;
        this.fastPollWindowMillis = Math.max(0, fastPollWindowSeconds) * 1000L;
        this.slowPollMillis = Math.max(1, slowPollSeconds) * 1000L;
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

    @Transactional
    public Map<String, Object> generateLink(int membershipDays) {
        requireConfigured();
        return createCardBackedLink(membershipDays);
    }

    @Transactional
    public Map<String, Object> generateImportedLink(String activationId,
                                                    String phone,
                                                    String serviceCode,
                                                    String countryId,
                                                    int membershipDays,
                                                    String smsCode) {
        requireApiKeyConfigured();
        String cleanActivationId = requireText(activationId, "activationId 不能为空");
        String cleanPhone = requireText(phone, "手机号不能为空");
        String cleanServiceCode = requireText(serviceCode, "service 不能为空");
        String cleanCountryId = requireText(countryId, "country 不能为空");
        String cleanSmsCode = smsCode == null ? "" : smsCode.trim();

        Map<String, Object> result = createCardBackedLink(membershipDays);
        Long linkId = (Long) result.get("linkId");
        Long attemptId = attemptMapper.insert(linkId, cleanServiceCode, cleanCountryId, MANUAL_IMPORT_IP);
        linkMapper.setCurrentAttempt(linkId, attemptId);
        attemptMapper.markReceiving(attemptId, cleanActivationId, cleanPhone);
        if (cleanSmsCode.isBlank()) {
            String apiKey = settingsService.getApiKey();
            boolean hadExistingSms = recordExistingSmsBaselineIfPresent(apiKey, attemptId, cleanActivationId);
            if (hadExistingSms) {
                HeroSmsResponse retryResponse = requestAnotherSmsAfterBaseline(apiKey, attemptId, cleanActivationId);
                if (retryResponse == null || retryResponse.getType() != HeroSmsResponse.Type.SUCCESS) {
                    throw new RuntimeException("HeroSMS 已购号码无法请求下一条短信: "
                            + firstNotBlank(retryResponse == null ? null : retryResponse.getErrorCode(),
                            retryResponse == null ? null : retryResponse.getRaw(), "SERVER_ERROR")
                            + "，请换一个仍在号码库 active-list 中的号码");
                }
                attemptMapper.markReceiving(attemptId,
                        firstNotBlank(retryResponse.getActivationId(), cleanActivationId),
                        firstNotBlank(retryResponse.getPhone(), cleanPhone));
            }
            linkMapper.startReceiving(linkId);
        } else {
            attemptMapper.finishSuccess(attemptId, cleanSmsCode, cleanSmsCode, 0, MANUAL_IMPORT_FINISH_RESULT, 0);
            linkMapper.markUsed(linkId);
        }

        result.put("attemptId", attemptId);
        result.put("activationId", cleanActivationId);
        result.put("phone", cleanPhone);
        putPhoneParts(result, cleanPhone, cleanCountryId);
        result.put("serviceCode", cleanServiceCode);
        result.put("countryId", cleanCountryId);
        result.put("smsCode", cleanSmsCode.isBlank() ? null : cleanSmsCode);
        result.put("imported", true);
        return result;
    }

    private Map<String, Object> createCardBackedLink(int membershipDays) {
        return linkFactory.createCardBackedLink(membershipDays);
    }

    public Map<String, Object> getLinkInfo(String token) {
        HeroSmsLink link = linkMapper.findByTokenHash(tokenUtil.hashToken(token));
        if (link == null) {
            throw new RuntimeException("HeroSMS 链接不存在或已失效");
        }
        if (isExpiredReceivableLink(link)) {
            linkMapper.markTerminal(link.getId(), HeroSmsStatuses.EXPIRED);
            link = linkMapper.findById(link.getId());
        }
        return statusResponse(link, link != null ? link.getCurrentAttemptId() : null);
    }

    public Map<String, Object> startAttempt(String token, String ipAddress) {
        HeroSmsLink link = linkMapper.findByTokenHash(tokenUtil.hashToken(token));
        if (link == null) {
            throw new RuntimeException("HeroSMS 链接不存在或已失效");
        }
        if (isExpiredReceivableLink(link)) {
            linkMapper.markTerminal(link.getId(), HeroSmsStatuses.EXPIRED);
            throw new RuntimeException("HeroSMS 链接已过期");
        }
        if (!canStartAttempt(link)) {
            return statusResponse(link, link.getCurrentAttemptId());
        }

        HeroSmsRuntimeConfig config = loadRequiredRuntimeConfig();
        HeroSmsThrottle.ActivationLease activationLease = heroSmsThrottle.tryAcquireActivation();
        if (activationLease == null) {
            throw new RuntimeException("HeroSMS 当前并发已满，请稍后重试");
        }
        if (linkMapper.startReceiving(link.getId()) != 1) {
            activationLease.close();
            HeroSmsLink latest = linkMapper.findById(link.getId());
            return statusResponse(latest, latest != null ? latest.getCurrentAttemptId() : null);
        }

        Long attemptId = recordAttemptStart(link.getId(), config.serviceCode(), config.countryId(), ipAddress);

        try {
            long availabilityStarted = System.nanoTime();
            heroSmsThrottle.acquireRequestSlot();
            Map<String, Object> availability = heroSmsClient.getWebOffers(config.serviceCode(), config.countryId());
            long availabilityDuration = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - availabilityStarted);
            eventMapper.insert(attemptId, "GET_RENT_AVAILABILITY", String.valueOf(availability), availabilityDuration);
            String availabilityError = rentAvailabilityError(availability, config.serviceCode(), config.countryId());
            if (!availabilityError.isBlank()) {
                String message = rentAvailabilityFailureMessage(availabilityError, availability, config.serviceCode(), config.countryId());
                finishStartProviderFailure(link.getId(), attemptId, availabilityError, message, 0, null);
                String publicMessage = "OUT_OF_STOCK_168".equals(availabilityError) ? message : friendlyProviderError(availabilityError);
                throw publicProviderException(availabilityError, publicMessage);
            }
            List<Integer> candidateRentHours = rentHourCandidates(availability, config.serviceCode(), config.countryId());
            if (candidateRentHours.isEmpty()) {
                String errorCode = "NO_NUMBERS";
                String message = rentAvailabilityFailureMessage(errorCode, availability, config.serviceCode(), config.countryId());
                finishStartProviderFailure(link.getId(), attemptId, errorCode, message, 0, null);
                throw publicProviderException(errorCode, friendlyProviderError(errorCode));
            }

            RentNumberResult rentResult = rentNumberWithFallback(config, attemptId, candidateRentHours);
            if (rentResult.response.getType() == HeroSmsResponse.Type.ERROR) {
                String errorCode = firstNotBlank(rentResult.response.getErrorCode(), "SERVER_ERROR");
                String message = "HeroSMS getRentNumber 失败: " + firstNotBlank(rentResult.response.getRaw(), errorCode);
                finishStartProviderFailure(link.getId(), attemptId, errorCode, message, 0, null);
                throw publicProviderException(errorCode, friendlyProviderError(errorCode));
            }
            LocalDateTime rentExpiresAt = parseHeroSmsDateTime(rentResult.response.getRentExpiresAt());
            attemptMapper.markRentReceiving(attemptId, rentResult.response.getActivationId(), rentResult.response.getPhone(), rentExpiresAt);
            recordExistingSmsBaselineIfPresent(config.apiKey(), attemptId, rentResult.response.getActivationId());
            Map<String, Object> result = statusResponse(linkMapper.findById(link.getId()), attemptId);
            result.put("rentHours", rentResult.rentHours);
            result.put("configuredRentHours", rentHours);
            return result;
        } catch (RuntimeException e) {
            activationLease.close();
            if (!(e instanceof HeroSmsPublicException)) {
                attemptMapper.finishFailure(attemptId, HeroSmsStatuses.ERROR, e.getMessage(), "EXCEPTION", 0, null);
                linkMapper.markTerminal(link.getId(), HeroSmsStatuses.ERROR);
            }
            throw e;
        } finally {
            activationLease.close();
        }
    }

    private RentNumberResult rentNumberWithFallback(HeroSmsRuntimeConfig config, Long attemptId, List<Integer> candidateRentHours) {
        TimedHeroResponse last = null;
        int lastHours = 0;
        for (Integer candidate : candidateRentHours) {
            int requestedRentHours = candidate == null ? 0 : candidate;
            if (requestedRentHours <= 0) {
                continue;
            }
            TimedHeroResponse response = rentNumberWithFallback(config, attemptId, requestedRentHours);
            if (response.getType() == HeroSmsResponse.Type.SUCCESS) {
                return new RentNumberResult(response, requestedRentHours);
            }
            last = response;
            lastHours = requestedRentHours;
            if (!shouldTryNextRentHours(response.getErrorCode())) {
                break;
            }
        }
        return new RentNumberResult(last != null ? last : new TimedHeroResponse(HeroSmsResponse.error("NO_NUMBERS", "NO_NUMBERS"), 0), lastHours);
    }

    private TimedHeroResponse rentNumberWithFallback(HeroSmsRuntimeConfig config, Long attemptId, int requestedRentHours) {
        eventMapper.insert(attemptId, "GET_RENT_NUMBER_CONTEXT",
                "action=getRentNumber&service=" + config.serviceCode()
                        + "&country=" + config.countryId()
                        + "&duration=" + requestedRentHours,
                0);
        TimedHeroResponse number = timed(() -> {
            heroSmsThrottle.acquireRequestSlot();
            return heroSmsClient.rentNumber(config.apiKey(), config.serviceCode(), config.countryId(), requestedRentHours);
        });
        eventMapper.insert(attemptId, "GET_RENT_NUMBER", number.getRaw(), number.durationMillis());
        return number;
    }

    private boolean shouldTryNextRentHours(String errorCode) {
        return switch (firstNotBlank(errorCode)) {
            case "NO_NUMBERS" -> true;
            default -> false;
        };
    }

    private boolean recordExistingSmsBaselineIfPresent(String apiKey, Long attemptId, String rentId) {
        String cleanRentId = firstNotBlank(rentId);
        if (apiKey == null || apiKey.isBlank() || attemptId == null || cleanRentId.isBlank()) {
            return false;
        }
        try {
            heroSmsThrottle.acquireRequestSlot();
            HeroSmsResponse status = heroSmsClient.getStatus(apiKey, cleanRentId);
            String code = status != null && status.getType() == HeroSmsResponse.Type.SUCCESS
                    ? firstNotBlank(status.getCode(), extractSmsCode(status.getSmsContent()), extractSmsCode(status.getRaw()))
                    : "";
            if (!code.isBlank()) {
                attemptMapper.markIgnoredSmsCode(attemptId, code);
                eventMapper.insert(attemptId, "SNAPSHOT_EXISTING_SMS_CODE", code, 0);
                return true;
            }
            ActiveActivationLookup active = findActiveActivation(apiKey, cleanRentId);
            if (active != null && active.found() && active.sms() != null && !active.sms().code().isBlank()) {
                attemptMapper.markIgnoredSmsCode(attemptId, active.sms().code());
                eventMapper.insert(attemptId, "SNAPSHOT_EXISTING_SMS_CODE", active.sms().raw(), 0);
                return true;
            }
        } catch (Exception e) {
            log.warn("记录 HeroSMS 已存在验证码基线失败 attempt={} rentId={}", attemptId, cleanRentId, e);
        }
        return false;
    }

    private HeroSmsResponse requestAnotherSmsAfterBaseline(String apiKey, Long attemptId, String rentId) {
        String cleanRentId = firstNotBlank(rentId);
        if (apiKey == null || apiKey.isBlank() || attemptId == null || cleanRentId.isBlank()) {
            return HeroSmsResponse.error("BAD_CONFIG", "BAD_CONFIG");
        }
        try {
            TimedHeroResponse response = timed(() -> {
                heroSmsThrottle.acquireRequestSlot();
                return heroSmsClient.reactivate(apiKey, cleanRentId);
            });
            if (response.getType() == HeroSmsResponse.Type.SUCCESS) {
                eventMapper.insert(attemptId, "REACTIVATE_SMS", response.getRaw(), response.durationMillis());
            } else {
                eventMapper.insert(attemptId, "REACTIVATE_SMS_ERROR",
                        firstNotBlank(response.getErrorCode(), response.getRaw()), response.durationMillis());
            }
            return response.delegate;
        } catch (Exception e) {
            log.warn("请求 HeroSMS 已购号码再次发送短信失败 attempt={} rentId={}", attemptId, cleanRentId, e);
            eventMapper.insert(attemptId, "REACTIVATE_SMS_ERROR", firstNotBlank(e.getMessage(), "EXCEPTION"), 0);
            return HeroSmsResponse.error(firstNotBlank(e.getMessage(), "EXCEPTION"), "EXCEPTION");
        }
    }

    private String activeListStatusRaw(Map<String, Object> item) {
        String smsText = firstNotBlank(stringValue(item.get("smsText")), stringValue(item.get("text")));
        String smsCode = firstNotBlank(stringValue(item.get("smsCode")), extractSmsCode(smsText));
        String rawSms = firstNotBlank(smsText, smsCode);
        if (rawSms.isBlank()) {
            return "";
        }
        return "STATUS_OK:" + rawSms;
    }

    private Long recordAttemptStart(Long linkId, String serviceCode, String countryId, String ipAddress) {
        if (transactionTemplate == null) {
            Long id = attemptMapper.insert(linkId, serviceCode, countryId, ipAddress);
            linkMapper.setCurrentAttempt(linkId, id);
            return id;
        }
        return transactionTemplate.execute(status -> {
            Long id = attemptMapper.insert(linkId, serviceCode, countryId, ipAddress);
            linkMapper.setCurrentAttempt(linkId, id);
            return id;
        });
    }

    private void finishStartProviderFailure(Long linkId, Long attemptId, String errorCode, String message, int polls, String finishResult) {
        String status = isRetryableStartError(errorCode) ? HeroSmsStatuses.TIMEOUT : HeroSmsStatuses.ERROR;
        attemptMapper.finishFailure(attemptId, status, message, firstNotBlank(errorCode, "SERVER_ERROR"), polls, finishResult);
        linkMapper.markTerminal(linkId, status);
    }

    private boolean isRetryableStartError(String errorCode) {
        return switch (firstNotBlank(errorCode)) {
            case "NO_NUMBERS", "NO_BALANCE", "CHANNELS_LIMIT", "SERVER_ERROR", "OUT_OF_STOCK_168" -> true;
            default -> false;
        };
    }

    private HeroSmsPublicException publicProviderException(String errorCode, String message) {
        String code = firstNotBlank(errorCode, "SERVER_ERROR");
        return new HeroSmsPublicException(code, firstNotBlank(message, friendlyProviderError(code)));
    }

    public Map<String, Object> getAttemptStatus(String token, Long attemptId) {
        HeroSmsLink link = linkMapper.findByTokenHash(tokenUtil.hashToken(token));
        if (link == null) {
            throw new RuntimeException("HeroSMS 链接不存在或已失效");
        }
        if (link.getCurrentAttemptId() == null || !link.getCurrentAttemptId().equals(attemptId)) {
            throw new RuntimeException("HeroSMS 接码任务不存在");
        }
        HeroSmsAttempt attempt = attemptMapper.findById(attemptId);
        if (isRentAttempt(attempt)) {
            pollRentAttemptIfNeeded(link, attempt);
        } else {
            pollImportedAttemptIfNeeded(link, attempt);
        }
        HeroSmsLink latest = linkMapper.findById(link.getId());
        return statusResponse(latest != null ? latest : link, attemptId);
    }

    public Map<String, Object> listLinks(int limit, int offset) {
        return adminService.listLinks(limit, offset);
    }

    public Map<String, Object> listPurchasedNumbers(int page, int length) {
        String apiKey = settingsService.getApiKey();
        if (apiKey == null || apiKey.isBlank()) {
            throw new RuntimeException("未配置 HeroSMS API Key");
        }
        int safePage = Math.max(page, 1);
        int safeLength = Math.min(Math.max(length, 1), 200);
        int targetStart = (safePage - 1) * safeLength;
        int targetEnd = targetStart + safeLength;
        List<Map<String, Object>> activeItems = new ArrayList<>();
        String rawStatus = "";

        for (int batchIndex = 0; batchIndex < ACTIVE_ACTIVATIONS_MAX_SCAN_BATCHES && activeItems.size() < targetEnd + 1; batchIndex++) {
            Map<String, Object> batch = heroSmsClient.getActiveActivations(
                    apiKey,
                    batchIndex * ACTIVE_ACTIVATIONS_SCAN_BATCH_SIZE,
                    ACTIVE_ACTIVATIONS_SCAN_BATCH_SIZE);
            rawStatus = firstNotBlank(stringValue(batch.get("rawStatus")), rawStatus);
            List<Map<String, Object>> items = withActiveListStatuses(batch);
            activeItems.addAll(items);
            if (itemsFrom(batch).size() < ACTIVE_ACTIVATIONS_SCAN_BATCH_SIZE) {
                break;
            }
        }

        int fromIndex = Math.min(targetStart, activeItems.size());
        int toIndex = Math.min(targetEnd, activeItems.size());
        int loadedCount = Math.min(activeItems.size(), targetEnd + 1);
        boolean hasNext = activeItems.size() > targetEnd;
        Map<String, Object> result = new HashMap<>();
        result.put("items", new ArrayList<>(activeItems.subList(fromIndex, toIndex)));
        result.put("rawStatus", rawStatus);
        result.put("page", safePage);
        result.put("length", safeLength);
        result.put("loadedCount", loadedCount);
        result.put("hasNext", hasNext);
        result.put("total", loadedCount);
        return result;
    }

    private List<Map<String, Object>> withActiveListStatuses(Map<String, Object> source) {
        List<Map<String, Object>> enrichedItems = new ArrayList<>();
        for (Map<String, Object> sourceItem : itemsFrom(source)) {
            Map<String, Object> item = new HashMap<>(sourceItem);
            if (isExpiredPurchasedNumber(item) || "8".equals(stringValue(item.get("status")))) {
                continue;
            }
            String activeStatusRaw = activeListStatusRaw(item);
            if (!activeStatusRaw.isBlank()) {
                item.put("activationStatusRaw", activeStatusRaw);
                item.put("activationStatusType", HeroSmsResponse.Type.SUCCESS.name());
                item.put("activationStatusCode", extractSmsCode(activeStatusRaw));
            } else {
                String activeStatus = stringValue(item.get("status"));
                if (!activeStatus.isBlank()) {
                    item.put("activationStatusRaw", null);
                    item.put("activationStatusType", HeroSmsResponse.Type.PENDING.name());
                    item.put("activationStatusCode", activeStatus);
                }
            }
            enrichedItems.add(item);
        }
        return enrichedItems;
    }

    private List<Map<String, Object>> itemsFrom(Map<String, Object> source) {
        Object rawItems = source.get("items");
        if (!(rawItems instanceof List<?> items)) {
            return List.of();
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object rawItem : items) {
            if (!(rawItem instanceof Map<?, ?> sourceItem)) {
                continue;
            }
            Map<String, Object> item = new HashMap<>();
            for (Map.Entry<?, ?> entry : sourceItem.entrySet()) {
                if (entry.getKey() != null) {
                    item.put(String.valueOf(entry.getKey()), entry.getValue());
                }
            }
            result.add(item);
        }
        return result;
    }

    private boolean isExpiredPurchasedNumber(Map<String, Object> item) {
        String remainingTime = stringValue(item.get("remainingTime"));
        if (remainingTime.isBlank()) {
            return false;
        }
        String[] parts = remainingTime.split(":");
        if (parts.length != 3) {
            return false;
        }
        try {
            return Long.parseLong(parts[0]) <= 0
                    && Long.parseLong(parts[1]) <= 0
                    && Long.parseLong(parts[2]) <= 0;
        } catch (Exception e) {
            return false;
        }
    }

    public Map<String, Object> resendPurchasedNumber(String rentId, String currentStatus) {
        String apiKey = settingsService.getApiKey();
        if (apiKey == null || apiKey.isBlank()) {
            throw new RuntimeException("未配置 HeroSMS API Key");
        }
        String cleanRentId = requireText(rentId, "Rent ID 不能为空");
        HeroSmsResponse current = heroSmsClient.getStatus(apiKey, cleanRentId);
        if (!canResendByProviderState(apiKey, cleanRentId, current)) {
            throw new RuntimeException("当前状态不允许重新发送短信");
        }
        HeroSmsResponse response = heroSmsClient.reactivate(apiKey, cleanRentId);
        if (response.getType() != HeroSmsResponse.Type.SUCCESS) {
            throw new RuntimeException("HeroSMS 重新发送短信失败: " + firstNotBlank(response.getErrorCode(), response.getRaw()));
        }
        Map<String, Object> result = new HashMap<>();
        result.put("rentId", cleanRentId);
        result.put("activationId", response.getActivationId());
        result.put("phone", response.getPhone());
        result.put("raw", response.getRaw());
        return result;
    }

    private boolean canResendByProviderState(String apiKey, String rentId, HeroSmsResponse current) {
        if (current != null && current.getType() == HeroSmsResponse.Type.SUCCESS && !firstNotBlank(current.getCode()).isBlank()) {
            return true;
        }
        ActiveActivationLookup active = findActiveActivation(apiKey, rentId);
        return active != null && active.found() && (active.sms() != null || "6".equals(active.status()));
    }

    public List<Map<String, Object>> listAttempts(int limit) {
        return adminService.listAttempts(limit);
    }

    public List<Map<String, Object>> listAttemptEvents(Long attemptId) {
        return adminService.listAttemptEvents(attemptId);
    }

    public Map<String, Object> stats() {
        return adminService.stats();
    }

    public Map<String, Object> listCountries(String requestedServiceCode) {
        String apiKey = settingsService.getApiKey();
        if (apiKey == null || apiKey.isBlank()) {
            throw new RuntimeException("未配置 HeroSMS API Key");
        }
        String serviceCode = cleanOrDefault(requestedServiceCode, settingsService.getServiceCode());
        Object countryRaw = heroSmsClient.getCountries(apiKey);
        Map<String, PriceInfo> prices = new HashMap<>();
        if (!serviceCode.isBlank()) {
            String countryId = settingsService.getCountryId();
            try {
                prices = parseWebOffers(heroSmsClient.getWebOffers(serviceCode, countryId), serviceCode, countryId);
            } catch (Exception e) {
                log.warn("查询 HeroSMS 7天租用价格失败 service={} country={}", serviceCode, countryId, e);
            }
        }

        List<Map<String, Object>> items = buildCountryItems(countryRaw, prices, false);
        Map<String, Object> result = new HashMap<>();
        result.put("serviceCode", serviceCode);
        result.put("rentHours", rentHours);
        result.put("items", items);
        return result;
    }

    public void revokeLink(Long linkId) {
        adminService.revokeLink(linkId);
    }

    @Transactional
    public int deleteLink(Long linkId) {
        return adminService.deleteLink(linkId);
    }

    private void runAttempt(Long linkId, Long attemptId, HeroSmsThrottle.ActivationLease activationLease) {
        String finishResult = null;
        int polls = 0;
        String activationId = null;
        try {
            HeroSmsLink link = linkMapper.findById(linkId);
            HeroSmsAttempt attempt = attemptMapper.findById(attemptId);
            if (link == null || attempt == null) {
                throw new RuntimeException("HeroSMS 接码数据不存在");
            }
            String apiKey = settingsService.getApiKey();
            if (apiKey == null || apiKey.isBlank()) {
                throw new RuntimeException("未配置 HeroSMS API Key");
            }

            TimedHeroResponse number = timed(() -> {
                heroSmsThrottle.acquireRequestSlot();
                return heroSmsClient.getNumber(apiKey, attempt.getServiceCode(), attempt.getCountryId());
            });
            eventMapper.insert(attemptId, "GET_NUMBER", number.getRaw(), number.durationMillis());
            if (number.getType() == HeroSmsResponse.Type.ERROR) {
                finishFailure(link, attemptId, HeroSmsStatuses.TIMEOUT, "HeroSMS getNumber 失败: " + number.getRaw(), number.getErrorCode(), polls, null);
                return;
            }

            activationId = number.getActivationId();
            attemptMapper.markReceiving(attemptId, activationId, number.getPhone());

            long startedAt = System.currentTimeMillis();
            long deadline = startedAt + receiveWindowMillis;
            while (System.currentTimeMillis() < deadline) {
                polls++;
                String currentActivationId = activationId;
                TimedHeroResponse status = timed(() -> {
                    heroSmsThrottle.acquireRequestSlot();
                    return heroSmsClient.getStatus(apiKey, currentActivationId);
                });
                eventMapper.insert(attemptId, "GET_STATUS", status.getRaw(), status.durationMillis());
                attemptMapper.updatePollCount(attemptId, polls);
                if (status.getType() == HeroSmsResponse.Type.SUCCESS) {
                    finishResult = finishActivation(apiKey, activationId, attemptId, 6);
                    int firstSmsSeconds = (int) Math.max(0, (System.currentTimeMillis() - startedAt) / 1000L);
                    attemptMapper.finishSuccess(attemptId, status.getCode(), status.getRaw(), polls, finishResult, firstSmsSeconds);
                    linkMapper.markUsed(link.getId());
                    return;
                }
                if (status.getType() == HeroSmsResponse.Type.ERROR) {
                    finishResult = finishActivation(apiKey, activationId, attemptId, 8);
                    finishFailure(link, attemptId, HeroSmsStatuses.ERROR, "HeroSMS getStatus 失败: " + status.getRaw(), status.getErrorCode(), polls, finishResult);
                    return;
                }
                sleepInterval(nextPollIntervalMillis(System.currentTimeMillis() - startedAt), deadline);
            }
            finishResult = finishActivation(apiKey, activationId, attemptId, 8);
            finishFailure(link, attemptId, HeroSmsStatuses.TIMEOUT, (receiveWindowMillis / 1000L) + "秒内未收到 HeroSMS 验证码", "TIMEOUT", polls, finishResult);
        } catch (Exception e) {
            log.error("HeroSMS 接码任务执行失败 link={} attempt={}", linkId, attemptId, e);
            HeroSmsLink link = linkMapper.findById(linkId);
            finishFailure(link, attemptId, HeroSmsStatuses.ERROR, e.getMessage(), "EXCEPTION", polls, finishResult);
        } finally {
            activationLease.close();
        }
    }

    private String finishActivation(String apiKey, String activationId, Long attemptId, int statusValue) {
        if (activationId == null || activationId.isBlank()) {
            return null;
        }
        try {
            TimedHeroResponse response = timed(() -> {
                heroSmsThrottle.acquireRequestSlot();
                return heroSmsClient.setStatus(apiKey, activationId, statusValue);
            });
            eventMapper.insert(attemptId, statusValue == 6 ? "SET_STATUS_FINISH" : "SET_STATUS_CANCEL", response.getRaw(), response.durationMillis());
            return response.getRaw();
        } catch (Exception e) {
            eventMapper.insert(attemptId, "SET_STATUS_ERROR", e.getMessage(), 0);
            return e.getMessage();
        }
    }

    private void finishFailure(HeroSmsLink link, Long attemptId, String status, String message, String errorCode, int polls, String finishResult) {
        try {
            attemptMapper.finishFailure(attemptId, status, message, errorCode, polls, finishResult);
        } catch (Exception ignore) {
            log.error("更新 HeroSMS attempt 失败状态出错 attempt={}", attemptId, ignore);
            try {
                attemptMapper.forceFinishFailureIfActive(attemptId, status, message, errorCode, polls, finishResult);
            } catch (Exception forceError) {
                log.error("兜底更新 HeroSMS attempt 失败状态仍然出错 attempt={}", attemptId, forceError);
            }
        }
        if (link != null) {
            try {
                linkMapper.markTerminal(link.getId(), status);
            } catch (Exception ignore) {
                log.warn("更新 HeroSMS link 终态出错 link={}", link.getId(), ignore);
            }
        }
    }

    private void pollImportedAttemptIfNeeded(HeroSmsLink link, HeroSmsAttempt attempt) {
        if (!isManualImportedReceivingAttempt(attempt)) {
            return;
        }
        int polls = (attempt.getPollCount() == null ? 0 : attempt.getPollCount()) + 1;
        if (isReceiveWindowTimedOut(attempt)) {
            finishImportedAttemptTimeout(link, attempt, polls);
            return;
        }
        String apiKey = settingsService.getApiKey();
        String finishResult = null;
        if (apiKey == null || apiKey.isBlank()) {
            finishFailure(link, attempt.getId(), HeroSmsStatuses.ERROR, "未配置 HeroSMS API Key", "BAD_CONFIG", polls, null);
            return;
        }
        try {
            TimedHeroResponse status = timed(() -> {
                heroSmsThrottle.acquireRequestSlot();
                return heroSmsClient.getStatus(apiKey, attempt.getActivationId());
            });
            eventMapper.insert(attempt.getId(), "GET_STATUS", status.getRaw(), status.durationMillis());
            attemptMapper.updatePollCount(attempt.getId(), polls);
            if (status.getType() == HeroSmsResponse.Type.SUCCESS) {
                String statusCode = firstNotBlank(status.getCode(), extractSmsCode(status.getSmsContent()), extractSmsCode(status.getRaw()));
                if (isIgnoredSmsCode(attempt, statusCode)) {
                    eventMapper.insert(attempt.getId(), "IGNORE_STALE_SMS_CODE", statusCode, 0);
                    return;
                }
                int firstSmsSeconds = firstSmsSeconds(attempt);
                attemptMapper.finishSuccess(attempt.getId(), statusCode, status.getRaw(), polls, finishResult, firstSmsSeconds);
                linkMapper.markUsed(link.getId());
            } else if (status.getType() == HeroSmsResponse.Type.ERROR) {
                if (handleActiveActivationFallback(link, attempt, apiKey, attempt.getActivationId(), polls, status.getErrorCode())) {
                    return;
                }
                finishFailure(link, attempt.getId(), HeroSmsStatuses.ERROR, "HeroSMS getStatus 失败: " + status.getRaw(), status.getErrorCode(), polls, finishResult);
            }
        } catch (Exception e) {
            log.warn("轮询手动导入 HeroSMS activation 失败 attempt={}", attempt.getId(), e);
            finishFailure(link, attempt.getId(), HeroSmsStatuses.ERROR, e.getMessage(), "EXCEPTION", polls, finishResult);
        }
    }

    @Scheduled(fixedDelay = 60000L)
    void cleanupStaleReceivingActivationAttempts() {
        LocalDateTime cutoff = LocalDateTime.now().minus(Duration.ofMillis(receiveWindowMillis));
        List<HeroSmsAttempt> staleAttempts = attemptMapper.findStaleReceivingActivationAttempts(cutoff, STALE_ACTIVATION_CLEANUP_BATCH_SIZE);
        for (HeroSmsAttempt attempt : staleAttempts) {
            if (!isManualImportedReceivingAttempt(attempt)) {
                continue;
            }
            int polls = (attempt.getPollCount() == null ? 0 : attempt.getPollCount()) + 1;
            HeroSmsLink link = attempt.getLinkId() == null ? null : linkMapper.findById(attempt.getLinkId());
            finishImportedAttemptTimeout(link, attempt, polls);
        }
    }

    private void pollRentAttemptIfNeeded(HeroSmsLink link, HeroSmsAttempt attempt) {
        if (attempt == null || !HeroSmsStatuses.RECEIVING.equals(attempt.getStatus())) {
            return;
        }
        int polls = (attempt.getPollCount() == null ? 0 : attempt.getPollCount()) + 1;
        if (attempt.getRentExpiresAt() != null && attempt.getRentExpiresAt().isBefore(LocalDateTime.now())) {
            finishFailure(link, attempt.getId(), HeroSmsStatuses.TIMEOUT, "HeroSMS 7天租用号码已到期，未收到验证码", "RENT_EXPIRED", polls, null);
            return;
        }
        String apiKey = settingsService.getApiKey();
        if (apiKey == null || apiKey.isBlank()) {
            finishFailure(link, attempt.getId(), HeroSmsStatuses.ERROR, "未配置 HeroSMS API Key", "BAD_CONFIG", polls, null);
            return;
        }
        String rentId = providerOrderId(attempt);
        if (rentId.isBlank()) {
            finishFailure(link, attempt.getId(), HeroSmsStatuses.ERROR, "HeroSMS rent id 为空", "BAD_RENT_ID", polls, null);
            return;
        }
        String finishResult = null;
        try {
            TimedHeroResponse status = timed(() -> {
                heroSmsThrottle.acquireRequestSlot();
                return heroSmsClient.getStatus(apiKey, rentId);
            });
            eventMapper.insert(attempt.getId(), "GET_STATUS", status.getRaw(), status.durationMillis());
            attemptMapper.updatePollCount(attempt.getId(), polls);
            if (status.getType() == HeroSmsResponse.Type.SUCCESS) {
                String statusCode = firstNotBlank(status.getCode(), extractSmsCode(status.getSmsContent()), extractSmsCode(status.getRaw()));
                if (isIgnoredSmsCode(attempt, statusCode)) {
                    eventMapper.insert(attempt.getId(), "IGNORE_STALE_SMS_CODE", statusCode, 0);
                    return;
                }
                TimedHeroResponse fullSms = timed(() -> {
                    heroSmsThrottle.acquireRequestSlot();
                    return heroSmsClient.getFullSms(apiKey, rentId);
                });
                eventMapper.insert(attempt.getId(), "GET_FULL_SMS", fullSms.getRaw(), fullSms.durationMillis());
                int firstSmsSeconds = firstSmsSeconds(attempt);
                String smsContent = fullSms.getType() == HeroSmsResponse.Type.SUCCESS
                        ? firstNotBlank(fullSms.getSmsContent(), fullSms.getRaw())
                        : firstNotBlank(status.getSmsContent(), status.getRaw());
                String smsCode = firstNotBlank(status.getCode(), fullSms.getCode());
                attemptMapper.finishSuccess(attempt.getId(), smsCode, smsContent, polls, finishResult, firstSmsSeconds);
                linkMapper.markUsed(link.getId());
            } else if (status.getType() == HeroSmsResponse.Type.ERROR) {
                if (handleActiveActivationFallback(link, attempt, apiKey, rentId, polls, status.getErrorCode())) {
                    return;
                }
                finishFailure(link, attempt.getId(), HeroSmsStatuses.ERROR, "HeroSMS getStatus 失败: " + status.getRaw(), status.getErrorCode(), polls, finishResult);
            } else if (shouldCheckActiveActivationsOnPending(polls)) {
                finishFromActiveActivationSmsIfPresent(link, attempt, apiKey, rentId, polls);
            }
        } catch (Exception e) {
            log.warn("轮询 HeroSMS rent 状态失败 attempt={}", attempt.getId(), e);
            finishFailure(link, attempt.getId(), HeroSmsStatuses.ERROR, e.getMessage(), "EXCEPTION", polls, finishResult);
        }
    }

    private boolean handleActiveActivationFallback(HeroSmsLink link, HeroSmsAttempt attempt, String apiKey, String activationId, int polls, String statusErrorCode) {
        ActiveActivationLookup active = findActiveActivation(apiKey, activationId);
        if (active == null || !active.found()) {
            return false;
        }
        ActiveActivationSms activeSms = active.sms();
        if (activeSms == null) {
            if (!"NOT_FOUND".equals(statusErrorCode)) {
                return false;
            }
            eventMapper.insert(attempt.getId(), "GET_ACTIVE_ACTIVATIONS_PENDING", active.raw(), 0);
            return true;
        }
        eventMapper.insert(attempt.getId(), "GET_ACTIVE_ACTIVATIONS_SMS", activeSms.raw(), 0);
        if (isIgnoredSmsCode(attempt, activeSms.code())) {
            eventMapper.insert(attempt.getId(), "IGNORE_STALE_SMS_CODE", activeSms.code(), 0);
            return true;
        }
        int firstSmsSeconds = firstSmsSeconds(attempt);
        attemptMapper.finishSuccess(attempt.getId(), activeSms.code(), activeSms.text(), polls, null, firstSmsSeconds);
        linkMapper.markUsed(link.getId());
        return true;
    }

    private boolean finishFromActiveActivationSmsIfPresent(HeroSmsLink link, HeroSmsAttempt attempt, String apiKey, String activationId, int polls) {
        ActiveActivationLookup active = findActiveActivation(apiKey, activationId);
        if (active == null || !active.found() || active.sms() == null) {
            return false;
        }
        ActiveActivationSms activeSms = active.sms();
        eventMapper.insert(attempt.getId(), "GET_ACTIVE_ACTIVATIONS_SMS", activeSms.raw(), 0);
        if (isIgnoredSmsCode(attempt, activeSms.code())) {
            eventMapper.insert(attempt.getId(), "IGNORE_STALE_SMS_CODE", activeSms.code(), 0);
            return true;
        }
        int firstSmsSeconds = firstSmsSeconds(attempt);
        attemptMapper.finishSuccess(attempt.getId(), activeSms.code(), activeSms.text(), polls, null, firstSmsSeconds);
        linkMapper.markUsed(link.getId());
        return true;
    }

    private boolean isIgnoredSmsCode(HeroSmsAttempt attempt, String smsCode) {
        String ignored = firstNotBlank(attempt == null ? "" : attempt.getIgnoredSmsCode());
        String code = firstNotBlank(smsCode);
        return !ignored.isBlank() && ignored.equals(code);
    }

    private boolean shouldCheckActiveActivationsOnPending(int polls) {
        return polls > 0 && polls % 3 == 0;
    }

    private ActiveActivationLookup findActiveActivation(String apiKey, String activationId) {
        String cleanActivationId = stringValue(activationId);
        if (cleanActivationId.isBlank()) {
            return null;
        }
        try {
            for (int batchIndex = 0; batchIndex < ACTIVE_ACTIVATIONS_MAX_SCAN_BATCHES; batchIndex++) {
                Map<String, Object> batch = heroSmsClient.getActiveActivations(
                        apiKey,
                        batchIndex * ACTIVE_ACTIVATIONS_SCAN_BATCH_SIZE,
                        ACTIVE_ACTIVATIONS_SCAN_BATCH_SIZE);
                List<Map<String, Object>> items = itemsFrom(batch);
                for (Map<String, Object> item : items) {
                    if (!cleanActivationId.equals(stringValue(item.get("rentId")))) {
                        continue;
                    }
                    String text = firstNotBlank(stringValue(item.get("smsText")), stringValue(item.get("smsCode")));
                    String code = firstNotBlank(stringValue(item.get("smsCode")), extractSmsCode(text));
                    String status = stringValue(item.get("status"));
                    if (!code.isBlank()) {
                        return new ActiveActivationLookup(true, new ActiveActivationSms(code, text, String.valueOf(item)), String.valueOf(item), status);
                    }
                    return new ActiveActivationLookup(true, null, String.valueOf(item), status);
                }
                if (items.size() < ACTIVE_ACTIVATIONS_SCAN_BATCH_SIZE) {
                    break;
                }
            }
        } catch (Exception e) {
            log.warn("通过 HeroSMS active activations 回查验证码失败 activationId={}", cleanActivationId, e);
        }
        return null;
    }

    private String extractSmsCode(String text) {
        Matcher matcher = SMS_CODE_PATTERN.matcher(text == null ? "" : text);
        return matcher.find() ? matcher.group(1) : "";
    }

    private boolean isManualImportedReceivingAttempt(HeroSmsAttempt attempt) {
        return attempt != null
                && HeroSmsStatuses.RECEIVING.equals(attempt.getStatus())
                && (PROVIDER_ORDER_ACTIVATION.equals(attempt.getProviderOrderType()) || MANUAL_IMPORT_IP.equals(attempt.getIpAddress()));
    }

    private boolean isReceiveWindowTimedOut(HeroSmsAttempt attempt) {
        return attempt != null
                && attempt.getStartedAt() != null
                && attempt.getStartedAt().plus(Duration.ofMillis(receiveWindowMillis)).isBefore(LocalDateTime.now());
    }

    private void finishImportedAttemptTimeout(HeroSmsLink link, HeroSmsAttempt attempt, int polls) {
        finishFailure(link, attempt.getId(), HeroSmsStatuses.TIMEOUT, receiveTimeoutMessage(), "TIMEOUT", polls, null);
    }

    private String receiveTimeoutMessage() {
        return (receiveWindowMillis / 1000L) + "秒内未收到 HeroSMS 验证码";
    }

    private int firstSmsSeconds(HeroSmsAttempt attempt) {
        if (attempt == null || attempt.getStartedAt() == null) {
            return 0;
        }
        return (int) Math.max(0L, Duration.between(attempt.getStartedAt(), LocalDateTime.now()).toSeconds());
    }

    private Map<String, Object> statusResponse(HeroSmsLink link, Long attemptId) {
        Map<String, Object> result = new HashMap<>();
        if (link == null) {
            result.put("success", false);
            result.put("status", "missing");
            return result;
        }
        HeroSmsAttempt attempt = attemptId != null ? attemptMapper.findById(attemptId) : null;
        result.put("success", HeroSmsStatuses.USED.equals(link.getStatus()));
        result.put("provider", "hero_sms");
        result.put("linkStatus", link.getStatus());
        result.put("attemptId", attemptId);
        result.put("membershipDays", link.getMembershipDays() != null ? link.getMembershipDays() : 0);
        result.put("usedAt", link.getUsedAt() != null ? link.getUsedAt().toString() : null);
        if (attempt != null) {
            result.put("attemptStatus", attempt.getStatus());
            result.put("activationId", attempt.getActivationId());
            result.put("phone", attempt.getPhone());
            putPhoneParts(result, attempt.getPhone(), attempt.getCountryId());
            result.put("providerOrderType", attempt.getProviderOrderType());
            result.put("providerOrderId", attempt.getProviderOrderId());
            result.put("rentExpiresAt", attempt.getRentExpiresAt() != null ? attempt.getRentExpiresAt().toString() : null);
            int actualRentHours = actualRentHours(attempt);
            if (actualRentHours > 0) {
                result.put("rentHours", actualRentHours);
            }
            result.put("configuredRentHours", rentHours);
            result.put("serviceCode", attempt.getServiceCode());
            result.put("countryId", attempt.getCountryId());
            result.put("pollCount", attempt.getPollCount());
            result.put("smsCode", attempt.getSmsCode());
            result.put("smsContent", attempt.getSmsContent());
            result.put("errorMsg", attempt.getErrorMsg());
            result.put("errorCode", attempt.getErrorCode());
            result.put("finishResult", attempt.getFinishResult());
            result.put("firstSmsSeconds", attempt.getFirstSmsSeconds());
            result.put("nextPollMs", nextClientPollMillis(attempt));
        }
        return result;
    }

    private int actualRentHours(HeroSmsAttempt attempt) {
        if (attempt == null || attempt.getStartedAt() == null || attempt.getRentExpiresAt() == null) {
            return 0;
        }
        long minutes = Duration.between(attempt.getStartedAt(), attempt.getRentExpiresAt()).toMinutes();
        if (minutes <= 0) {
            return 0;
        }
        return (int) Math.max(1L, Math.round(minutes / 60.0d));
    }

    private void putPhoneParts(Map<String, Object> result, String phone, String countryId) {
        String phoneDigits = digitsOnly(phone);
        String countryDigits = phoneCountryCodeFor(countryId);
        if (phoneDigits.isBlank() || countryDigits.isBlank() || !phoneDigits.startsWith(countryDigits)) {
            result.put("phoneCountryCode", "");
            result.put("phoneLocalNumber", phone == null ? "" : phone.trim());
            return;
        }
        String localNumber = phoneDigits.substring(countryDigits.length());
        if (localNumber.isBlank()) {
            result.put("phoneCountryCode", "");
            result.put("phoneLocalNumber", phone == null ? "" : phone.trim());
            return;
        }
        result.put("phoneCountryCode", "+" + countryDigits);
        result.put("phoneLocalNumber", localNumber);
    }

    private String phoneCountryCodeFor(String countryId) {
        String countryDigits = digitsOnly(countryId);
        return switch (countryDigits) {
            case "16" -> "44";
            default -> countryDigits;
        };
    }

    private String digitsOnly(String value) {
        if (value == null) {
            return "";
        }
        return value.replaceAll("\\D", "");
    }

    private boolean isRentAttempt(HeroSmsAttempt attempt) {
        return attempt != null && PROVIDER_ORDER_RENT.equals(attempt.getProviderOrderType());
    }

    private String providerOrderId(HeroSmsAttempt attempt) {
        return firstNotBlank(attempt == null ? "" : attempt.getProviderOrderId(), attempt == null ? "" : attempt.getActivationId());
    }

    private LocalDateTime parseHeroSmsDateTime(String value) {
        String clean = value == null ? "" : value.trim();
        if (clean.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(clean);
        } catch (Exception ignore) {
            try {
                return LocalDateTime.parse(clean.replace(" ", "T"));
            } catch (Exception e) {
                log.warn("HeroSMS rent endDate 解析失败 value={}", value);
                return null;
            }
        }
    }

    private String friendlyProviderError(String errorCode) {
        if (errorCode == null || errorCode.isBlank()) {
            return "未知错误";
        }
        return switch (errorCode) {
            case "NO_BALANCE" -> "HeroSMS 余额不足";
            case "NO_NUMBERS" -> "HeroSMS 暂无可用号码";
            case "BAD_SERVICE" -> "HeroSMS service 配置错误";
            case "CHANNELS_LIMIT" -> "HeroSMS 账号并发受限";
            case "SERVER_ERROR" -> "HeroSMS 服务端错误";
            case "BAD_DURATION" -> "HeroSMS 不支持当前租用时长";
            case "OUT_OF_STOCK" -> "HeroSMS 当前国家没有 7 天租用库存";
            case "OUT_OF_STOCK_168" -> "HeroSMS 当前没有 " + rentHours + " 小时租用库存";
            default -> errorCode;
        };
    }

    private String rentAvailabilityFailureMessage(String errorCode, Map<String, Object> raw, String serviceCode, String countryId) {
        return switch (firstNotBlank(errorCode)) {
            case "NO_NUMBERS" -> "HeroSMS 当前 service/country 没有 " + rentHours + " 小时租用号码";
            case "OUT_OF_STOCK_168" -> {
                int highestHours = highestAvailableRentHours(raw, serviceCode, countryId);
                String prefix = highestHours > 0 ? "HeroSMS 当前最高可用租期为 " + highestHours + " 小时，" : "HeroSMS 当前";
                yield prefix + "暂无 " + rentHours + " 小时库存";
            }
            case "BAD_DURATION" -> "HeroSMS 当前返回的租期和配置不一致，配置为 " + rentHours + " 小时";
            default -> "HeroSMS 7天租用可用性校验失败: " + friendlyProviderError(errorCode);
        };
    }

    private void requireConfigured() {
        loadRequiredRuntimeConfig();
    }

    private void requireApiKeyConfigured() {
        String apiKey = settingsService.getApiKey();
        if (apiKey == null || apiKey.isBlank()) {
            throw new RuntimeException("未配置 HeroSMS API Key");
        }
    }

    private HeroSmsRuntimeConfig loadRequiredRuntimeConfig() {
        return runtimeConfigService.requiredConfig();
    }

    private String cleanOrDefault(String value, String fallback) {
        String clean = value == null ? "" : value.trim();
        return clean.isBlank() ? (fallback == null ? "" : fallback.trim()) : clean;
    }

    private String requireText(String value, String message) {
        String clean = value == null ? "" : value.trim();
        if (clean.isBlank()) {
            throw new RuntimeException(message);
        }
        return clean;
    }

    @SuppressWarnings("unchecked")
    private Map<String, PriceInfo> parseRentAvailability(Map<String, Object> raw, String serviceCode, String countryId) {
        Map<String, PriceInfo> result = new HashMap<>();
        if (raw == null || serviceCode == null || serviceCode.isBlank() || countryId == null || countryId.isBlank()) {
            return result;
        }
        Object servicesRaw = raw.get("services");
        if (!(servicesRaw instanceof Map<?, ?> services)) {
            return result;
        }
        Object serviceRaw = services.get(serviceCode);
        if (!(serviceRaw instanceof Map<?, ?> service)) {
            return result;
        }
        PriceInfo info = new PriceInfo();
        info.cost = firstNotBlank(stringValue(service.get("cost")), stringValue(service.get("price")));
        info.count = countValue(firstNotBlankObject(service.get("quant"), service.get("count")));
        result.put(countryId, info);
        return result;
    }

    private String rentAvailabilityError(Map<String, Object> raw, String serviceCode, String countryId) {
        String providerError = jsonProviderError(raw);
        if (!providerError.isBlank()) {
            return providerError;
        }
        int realHours = intValue(raw == null ? null : raw.get("realHours"));
        if (realHours > 0 && realHours != rentHours) {
            return "BAD_DURATION";
        }
        if (!rentHourCandidates(raw, serviceCode, countryId).isEmpty()) {
            return "";
        }
        return "NO_NUMBERS";
    }

    private int selectRentHours(Map<String, Object> raw, String serviceCode, String countryId) {
        List<Integer> candidates = rentHourCandidates(raw, serviceCode, countryId);
        return candidates.isEmpty() ? 0 : candidates.get(0);
    }

    private List<Integer> rentHourCandidates(Map<String, Object> raw, String serviceCode, String countryId) {
        return new ArrayList<>(availableRentHours(raw, serviceCode, countryId));
    }

    private String jsonProviderError(Map<String, Object> raw) {
        if (raw == null) {
            return "SERVER_ERROR";
        }
        String status = stringValue(raw.get("status"));
        if (!"error".equalsIgnoreCase(status)) {
            return "";
        }
        return firstNotBlank(stringValue(raw.get("message")), stringValue(raw.get("error")), stringValue(raw.get("title")), "SERVER_ERROR");
    }

    private Object firstNotBlankObject(Object... values) {
        for (Object value : values) {
            if (!stringValue(value).isBlank()) {
                return value;
            }
        }
        return null;
    }

    private int countValue(Object raw) {
        if (raw instanceof Map<?, ?> map) {
            return intValue(firstNotBlankObject(map.get("current"), map.get("total")));
        }
        return intValue(raw);
    }

    private Map<String, PriceInfo> parseWebOffers(Map<String, Object> raw, String serviceCode, String countryId) {
        Map<String, PriceInfo> result = new HashMap<>();
        if (raw == null || serviceCode == null || serviceCode.isBlank() || countryId == null || countryId.isBlank()) {
            return result;
        }
        Object dataRaw = raw.get("data");
        if (!(dataRaw instanceof Map<?, ?> data)) {
            return result;
        }
        Object serviceRaw = data.get(serviceCode);
        if (!(serviceRaw instanceof Map<?, ?> service)) {
            return result;
        }
        Object operatorsRaw = service.get("operators");
        if (!(operatorsRaw instanceof List<?> operators)) {
            return result;
        }
        PriceInfo best = null;
        for (Object operatorRaw : operators) {
            if (!(operatorRaw instanceof Map<?, ?> operator)) {
                continue;
            }
            PriceInfo info = priceInfoFromWebRentOffers(operator.get("rentOffers"));
            if (info == null || info.count <= 0) {
                continue;
            }
            if (best == null || priceNumber(info.cost) < priceNumber(best.cost)) {
                best = info;
            }
        }
        if (best != null) {
            result.put(countryId, best);
        }
        return result;
    }

    private PriceInfo priceInfoFromWebRentOffers(Object rentOffersRaw) {
        if (!(rentOffersRaw instanceof Map<?, ?> rentOffers)) {
            return null;
        }
        Object smsOffersRaw = rentOffers.get("0");
        if (!(smsOffersRaw instanceof Map<?, ?> smsOffers)) {
            return null;
        }
        Object offerRaw = smsOffers.get(String.valueOf(rentHours));
        if (!(offerRaw instanceof Map<?, ?> offer)) {
            return null;
        }
        PriceInfo info = new PriceInfo();
        info.cost = stringValue(offer.get("price"));
        info.count = intValue(offer.get("count"));
        return info;
    }

    private int highestAvailableRentHours(Map<String, Object> raw, String serviceCode, String countryId) {
        List<Integer> hours = availableRentHours(raw, serviceCode, countryId);
        return hours.isEmpty() ? 0 : hours.get(0);
    }

    private List<Integer> availableRentHours(Map<String, Object> raw, String serviceCode, String countryId) {
        List<Integer> hours = new ArrayList<>();
        if (raw == null || serviceCode == null || serviceCode.isBlank() || countryId == null || countryId.isBlank()) {
            return hours;
        }
        Object dataRaw = raw.get("data");
        if (!(dataRaw instanceof Map<?, ?> data)) {
            return hours;
        }
        Object serviceRaw = data.get(serviceCode);
        if (!(serviceRaw instanceof Map<?, ?> service)) {
            return hours;
        }
        Object operatorsRaw = service.get("operators");
        if (!(operatorsRaw instanceof List<?> operators)) {
            return hours;
        }
        for (Object operatorRaw : operators) {
            if (!(operatorRaw instanceof Map<?, ?> operator)) {
                continue;
            }
            Object rentOffersRaw = operator.get("rentOffers");
            if (!(rentOffersRaw instanceof Map<?, ?> rentOffers)) {
                continue;
            }
            Object smsOffersRaw = rentOffers.get("0");
            if (!(smsOffersRaw instanceof Map<?, ?> smsOffers)) {
                continue;
            }
            for (Map.Entry<?, ?> entry : smsOffers.entrySet()) {
                if (!(entry.getValue() instanceof Map<?, ?> offer) || intValue(offer.get("count")) <= 0) {
                    continue;
                }
                int hour = intValue(entry.getKey());
                if (hour > 0 && !hours.contains(hour)) {
                    hours.add(hour);
                }
            }
        }
        hours.sort(Comparator.reverseOrder());
        return hours;
    }

    private double priceNumber(String value) {
        try {
            return Double.parseDouble(value);
        } catch (Exception e) {
            return Double.MAX_VALUE;
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, PriceInfo> parsePrices(Map<String, Object> raw, String serviceCode) {
        Map<String, PriceInfo> result = new HashMap<>();
        if (raw == null) {
            return result;
        }
        raw.forEach((countryId, countryValue) -> {
            if (!(countryValue instanceof Map<?, ?> countryMap)) {
                return;
            }
            Object serviceValue = countryMap.get(serviceCode);
            if (!(serviceValue instanceof Map<?, ?> serviceMap) && !countryMap.isEmpty()) {
                serviceValue = countryMap.values().iterator().next();
            }
            if (!(serviceValue instanceof Map<?, ?> serviceMap)) {
                return;
            }
            PriceInfo info = new PriceInfo();
            info.cost = stringValue(serviceMap.get("cost"));
            info.count = intValue(serviceMap.get("count"));
            result.put(countryId, info);
        });
        return result;
    }

    private List<Map<String, Object>> buildCountryItems(Object rawCountries, Map<String, PriceInfo> prices, boolean onlyPriced) {
        List<Map<String, Object>> items = new ArrayList<>();
        if (rawCountries == null) {
            return items;
        }
        if (rawCountries instanceof Map<?, ?> countryMap) {
            countryMap.forEach((key, value) -> addCountryItem(items, key, value, prices, onlyPriced));
        } else if (rawCountries instanceof List<?> countryList) {
            countryList.forEach(value -> addCountryItem(items, null, value, prices, onlyPriced));
        }
        prices.forEach((id, price) -> {
            boolean exists = items.stream().anyMatch(item -> id.equals(item.get("id")));
            if (!exists) {
                Map<String, Object> item = new HashMap<>();
                item.put("id", id);
                item.put("phoneCode", "");
                item.put("name", "国家 " + id);
                item.put("eng", "");
                item.put("chn", "");
                item.put("rus", "");
                item.put("visible", true);
                item.put("cost", price.cost);
                item.put("count", price.count);
                items.add(item);
            }
        });
        items.sort(Comparator
                .comparing((Map<String, Object> item) -> intValue(item.get("count")) <= 0)
                .thenComparing(item -> String.valueOf(item.get("name"))));
        return items;
    }

    private void addCountryItem(List<Map<String, Object>> items, Object key, Object value, Map<String, PriceInfo> prices, boolean onlyPriced) {
        if (!(value instanceof Map<?, ?> country)) {
            return;
        }
        String id = stringValue(country.get("id"));
        if (id.isBlank()) {
            id = stringValue(key);
        }
        if (id.isBlank()) {
            return;
        }
        PriceInfo price = prices.get(id);
        if (onlyPriced && price == null) {
            return;
        }
        Map<String, Object> item = new HashMap<>();
        item.put("id", id);
        item.put("phoneCode", key == null ? "" : stringValue(key));
        item.put("name", firstNotBlank(stringValue(country.get("chn")), stringValue(country.get("eng")), stringValue(country.get("rus")), id));
        item.put("eng", stringValue(country.get("eng")));
        item.put("chn", stringValue(country.get("chn")));
        item.put("rus", stringValue(country.get("rus")));
        item.put("visible", intValue(country.get("visible")) != 0);
        item.put("cost", price != null ? price.cost : "");
        item.put("count", price != null ? price.count : null);
        items.add(item);
    }

    private String firstNotBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    private String stringValue(Object value) {
        return value == null ? "" : value.toString().trim();
    }

    private int intValue(Object value) {
        if (value == null) {
            return 0;
        }
        try {
            return (int) Math.round(Double.parseDouble(value.toString()));
        } catch (Exception e) {
            return 0;
        }
    }

    private boolean canStartAttempt(HeroSmsLink link) {
        return link != null && (HeroSmsStatuses.PENDING.equals(link.getStatus()) || HeroSmsStatuses.TIMEOUT.equals(link.getStatus()));
    }

    private boolean isExpiredReceivableLink(HeroSmsLink link) {
        if (link == null || link.getExpiresAt() == null || !link.getExpiresAt().isBefore(LocalDateTime.now())) {
            return false;
        }
        String status = link.getStatus();
        return HeroSmsStatuses.PENDING.equals(status) || HeroSmsStatuses.TIMEOUT.equals(status) || HeroSmsStatuses.RECEIVING.equals(status);
    }

    private void sleepInterval(long intervalMillis, long deadlineMillis) {
        try {
            long remaining = deadlineMillis - System.currentTimeMillis();
            if (remaining > 0) {
                Thread.sleep(Math.min(intervalMillis, remaining));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("HeroSMS 接码任务被中断");
        }
    }

    private long nextPollIntervalMillis(long elapsedMillis) {
        return elapsedMillis < fastPollWindowMillis ? fastPollMillis : slowPollMillis;
    }

    private long nextClientPollMillis(HeroSmsAttempt attempt) {
        if (attempt == null || !HeroSmsStatuses.RECEIVING.equals(attempt.getStatus())) {
            return 0L;
        }
        long elapsedMillis = 0L;
        if (attempt.getStartedAt() != null) {
            elapsedMillis = Math.max(0L, Duration.between(attempt.getStartedAt(), LocalDateTime.now()).toMillis());
        }
        return nextPollIntervalMillis(elapsedMillis);
    }

    private TimedHeroResponse timed(Supplier<HeroSmsResponse> supplier) {
        long started = System.nanoTime();
        HeroSmsResponse response = supplier.get();
        long durationMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
        return new TimedHeroResponse(response, durationMillis);
    }

    private static class TimedHeroResponse {
        private final HeroSmsResponse delegate;
        private final long durationMillis;

        private TimedHeroResponse(HeroSmsResponse delegate, long durationMillis) {
            this.delegate = delegate;
            this.durationMillis = Math.max(0, durationMillis);
        }

        private HeroSmsResponse.Type getType() { return delegate.getType(); }
        private String getRaw() { return delegate.getRaw(); }
        private String getActivationId() { return delegate.getActivationId(); }
        private String getPhone() { return delegate.getPhone(); }
        private String getCode() { return delegate.getCode(); }
        private String getSmsContent() { return delegate.getSmsContent(); }
        private String getRentExpiresAt() { return delegate.getRentExpiresAt(); }
        private String getErrorCode() { return delegate.getErrorCode(); }
        private long durationMillis() { return durationMillis; }
    }

    private static class RentNumberResult {
        private final TimedHeroResponse response;
        private final int rentHours;

        private RentNumberResult(TimedHeroResponse response, int rentHours) {
            this.response = response;
            this.rentHours = rentHours;
        }
    }

    private record ActiveActivationSms(String code, String text, String raw) {
    }

    private record ActiveActivationLookup(boolean found, ActiveActivationSms sms, String raw, String status) {
    }

    private static class PriceInfo {
        private String cost = "";
        private int count = 0;
    }

}
