package org.xxg.backend.backend.service.herosms;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class HeroSmsThrottle {
    private final int maxRps;
    private final Semaphore concurrentActivations;
    private final Deque<Long> requestTimes = new ArrayDeque<>();

    public HeroSmsThrottle(
            @Value("${hero-sms.max-rps:20}") int maxRps,
            @Value("${hero-sms.max-concurrent-activations:10}") int maxConcurrentActivations) {
        this.maxRps = Math.max(1, maxRps);
        this.concurrentActivations = new Semaphore(Math.max(1, maxConcurrentActivations));
    }

    public ActivationLease tryAcquireActivation() {
        if (!concurrentActivations.tryAcquire()) {
            return null;
        }
        return new ActivationLease(concurrentActivations);
    }

    int availableActivationPermits() {
        return concurrentActivations.availablePermits();
    }

    public void acquireRequestSlot() {
        synchronized (requestTimes) {
            while (true) {
                long now = System.currentTimeMillis();
                while (!requestTimes.isEmpty() && now - requestTimes.peekFirst() >= 1000L) {
                    requestTimes.removeFirst();
                }
                if (requestTimes.size() < maxRps) {
                    requestTimes.addLast(now);
                    return;
                }
                long sleepMs = Math.max(1L, 1000L - (now - requestTimes.peekFirst()));
                try {
                    requestTimes.wait(sleepMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException("HeroSMS 请求限速等待被中断");
                }
            }
        }
    }

    public static class ActivationLease implements AutoCloseable {
        private final Semaphore semaphore;
        private final AtomicBoolean closed = new AtomicBoolean(false);

        private ActivationLease(Semaphore semaphore) {
            this.semaphore = semaphore;
        }

        @Override
        public void close() {
            if (closed.compareAndSet(false, true)) {
                semaphore.release();
            }
        }
    }
}
