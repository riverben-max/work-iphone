package org.xxg.backend.backend.service.herosms;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class HeroSmsThrottleTest {
    @Test
    void activationLeaseBoundsConcurrencyAndRelease() {
        HeroSmsThrottle throttle = new HeroSmsThrottle(20, 1);

        HeroSmsThrottle.ActivationLease lease = throttle.tryAcquireActivation();
        assertNotNull(lease);
        assertEquals(0, throttle.availableActivationPermits());
        assertNull(throttle.tryAcquireActivation());

        lease.close();
        assertEquals(1, throttle.availableActivationPermits());

        lease.close();
        assertEquals(1, throttle.availableActivationPermits());
    }
}
