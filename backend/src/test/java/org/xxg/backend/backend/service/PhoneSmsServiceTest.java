package org.xxg.backend.backend.service;

import org.junit.jupiter.api.Test;
import org.xxg.backend.backend.entity.PhoneCardBinding;
import org.xxg.backend.backend.mapper.AdminMapper;
import org.xxg.backend.backend.mapper.CardMapper;
import org.xxg.backend.backend.mapper.PhoneCardBindingMapper;
import org.xxg.backend.backend.mapper.PhoneNumberMapper;
import org.xxg.backend.backend.mapper.SmsAttemptEventMapper;
import org.xxg.backend.backend.mapper.SmsAttemptMapper;
import org.xxg.backend.backend.service.sms.SmsProviderClient;
import org.xxg.backend.backend.util.PhoneSmsTokenUtil;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PhoneSmsServiceTest {
    @Test
    void startAttemptDoesNotCreateSecondTaskWhenBindingAlreadyReceiving() {
        PhoneNumberMapper phoneNumberMapper = mock(PhoneNumberMapper.class);
        PhoneCardBindingMapper bindingMapper = mock(PhoneCardBindingMapper.class);
        SmsAttemptMapper attemptMapper = mock(SmsAttemptMapper.class);
        SmsAttemptEventMapper eventMapper = mock(SmsAttemptEventMapper.class);
        CardService cardService = mock(CardService.class);
        CardMapper cardMapper = mock(CardMapper.class);
        AdminMapper adminMapper = mock(AdminMapper.class);
        PhoneSmsSettingsService settingsService = mock(PhoneSmsSettingsService.class);
        SmsProviderClient smsProviderClient = mock(SmsProviderClient.class);
        PhoneSmsTokenUtil tokenUtil = mock(PhoneSmsTokenUtil.class);

        PhoneCardBinding pending = new PhoneCardBinding();
        pending.setId(1L);
        pending.setPhoneNumberId(2L);
        pending.setStatus("pending");
        pending.setExpiresAt(LocalDateTime.now().plusMinutes(5));

        PhoneCardBinding receiving = new PhoneCardBinding();
        receiving.setId(1L);
        receiving.setPhoneNumberId(2L);
        receiving.setStatus("receiving");
        receiving.setCurrentAttemptId(100L);

        when(tokenUtil.hashToken("token")).thenReturn("hash");
        when(bindingMapper.findByTokenHash("hash")).thenReturn(pending);
        when(bindingMapper.startReceiving(1L)).thenReturn(0);
        when(bindingMapper.findById(1L)).thenReturn(receiving);

        // 测试不依赖事务管理器，传 null 让 service 走降级分支（与生产路径在并发保护语义上一致）
        PhoneSmsService service = new PhoneSmsService(
                phoneNumberMapper,
                bindingMapper,
                attemptMapper,
                eventMapper,
                cardService,
                cardMapper,
                adminMapper,
                settingsService,
                smsProviderClient,
                tokenUtil,
                null,
                3,
                8,
                120,
                2,
                30,
                5,
                4,
                8,
                100);

        assertEquals(100L, service.startAttempt("token", "127.0.0.1").get("attemptId"));
        verify(attemptMapper, never()).insert(1L, "127.0.0.1");
        service.shutdown();
    }

    @Test
    void nextPollIntervalUsesFastWindowThenSlowInterval() {
        PhoneSmsService service = new PhoneSmsService(
                mock(PhoneNumberMapper.class),
                mock(PhoneCardBindingMapper.class),
                mock(SmsAttemptMapper.class),
                mock(SmsAttemptEventMapper.class),
                mock(CardService.class),
                mock(CardMapper.class),
                mock(AdminMapper.class),
                mock(PhoneSmsSettingsService.class),
                mock(SmsProviderClient.class),
                mock(PhoneSmsTokenUtil.class),
                null,
                3,
                8,
                120,
                2,
                30,
                5,
                4,
                8,
                100);

        assertEquals(2000L, service.nextPollIntervalMillis(29_999L));
        assertEquals(5000L, service.nextPollIntervalMillis(30_000L));
        service.shutdown();
    }
}
