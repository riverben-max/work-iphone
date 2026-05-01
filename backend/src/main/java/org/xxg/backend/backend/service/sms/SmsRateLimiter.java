package org.xxg.backend.backend.service.sms;

import org.redisson.api.RAtomicLong;
import org.redisson.api.RedissonClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

@Component
public class SmsRateLimiter {
    private static final Logger log = LoggerFactory.getLogger(SmsRateLimiter.class);

    @Autowired(required = false)
    private RedissonClient redissonClient;

    @Value("${phone-sms.rate-limit.max-per-minute:5}")
    private int maxPerMinute;

    // Redisson 不可用时降级为本地内存计数（生产环境强烈建议接入 Redis）
    private final ConcurrentHashMap<String, AtomicLong> fallback = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> fallbackResetAt = new ConcurrentHashMap<>();

    /**
     * 记录一次访问并判断是否超限
     * @param scope 限流维度（如 "ip" / "token"）
     * @param key 实际值
     * @return true=允许，false=超限
     */
    public boolean tryAcquire(String scope, String key) {
        if (key == null || key.isEmpty()) {
            return true;
        }
        long currentMinute = System.currentTimeMillis() / 60000L;
        String bucketKey = "phone-sms:rl:" + scope + ":" + key + ":" + currentMinute;

        if (redissonClient != null) {
            try {
                RAtomicLong counter = redissonClient.getAtomicLong(bucketKey);
                long current = counter.incrementAndGet();
                if (current == 1L) {
                    counter.expire(70, TimeUnit.SECONDS);
                }
                return current <= maxPerMinute;
            } catch (Exception e) {
                log.warn("Redis 限流失败，降级到本地计数: {}", e.getMessage());
            }
        }
        return tryAcquireLocal(bucketKey);
    }

    private boolean tryAcquireLocal(String bucketKey) {
        long now = System.currentTimeMillis();
        AtomicLong counter = fallback.computeIfAbsent(bucketKey, k -> {
            fallbackResetAt.put(k, now + 70_000L);
            return new AtomicLong(0);
        });
        Long resetAt = fallbackResetAt.get(bucketKey);
        if (resetAt != null && now > resetAt) {
            fallback.remove(bucketKey);
            fallbackResetAt.remove(bucketKey);
            return tryAcquireLocal(bucketKey);
        }
        return counter.incrementAndGet() <= maxPerMinute;
    }
}
