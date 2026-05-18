package org.xxg.backend.backend.service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.xxg.backend.backend.entity.Admin;
import org.xxg.backend.backend.entity.Card;
import org.xxg.backend.backend.entity.HeroSmsAttempt;
import org.xxg.backend.backend.entity.HeroSmsLink;
import org.xxg.backend.backend.mapper.AdminMapper;
import org.xxg.backend.backend.mapper.CardMapper;
import org.xxg.backend.backend.mapper.HeroSmsAttemptMapper;
import org.xxg.backend.backend.mapper.HeroSmsEventMapper;
import org.xxg.backend.backend.mapper.HeroSmsLinkMapper;
import org.xxg.backend.backend.service.herosms.HeroSmsResponse;
import org.xxg.backend.backend.service.herosms.HeroSmsClient;
import org.xxg.backend.backend.service.herosms.HeroSmsPublicException;
import org.xxg.backend.backend.service.herosms.HeroSmsThrottle;
import org.xxg.backend.backend.util.PhoneSmsTokenUtil;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HeroSmsServiceTest {
    @Test
    void generateImportedLinkWithSmsCodeStoresSuccessfulAttemptWithoutBuyingNumber() {
        HeroSmsLinkMapper linkMapper = mock(HeroSmsLinkMapper.class);
        HeroSmsAttemptMapper attemptMapper = mock(HeroSmsAttemptMapper.class);
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        CardService cardService = mock(CardService.class);
        CardMapper cardMapper = mock(CardMapper.class);
        AdminMapper adminMapper = mock(AdminMapper.class);
        PhoneSmsTokenUtil tokenUtil = mock(PhoneSmsTokenUtil.class);

        Admin admin = new Admin();
        admin.setId(1L);
        admin.setUsername("admin");
        Card generated = new Card();
        generated.setCardKey("CARD-1");
        Card persisted = new Card();
        persisted.setId(9L);
        persisted.setCardKey("CARD-1");

        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("admin", "n/a"));
        when(settingsService.getApiKey()).thenReturn("key");
        when(adminMapper.findByUsername("admin")).thenReturn(admin);
        when(cardService.createCards(1, "time", 30, 0, "web", "sha1", 0,
                "admin", 1L, "admin", null)).thenReturn(List.of(generated));
        when(cardMapper.findByCardKey("CARD-1")).thenReturn(persisted);
        when(tokenUtil.generateToken()).thenReturn("token-12345678");
        when(tokenUtil.hashToken("token-12345678")).thenReturn("hash");
        when(linkMapper.insert(eq(9L), eq("hash"), eq("12345678"), any(LocalDateTime.class), eq(30))).thenReturn(20L);
        when(attemptMapper.insert(20L, "ot", "3", "manual-import")).thenReturn(30L);

        try {
            HeroSmsService service = newService(linkMapper, attemptMapper, mock(HeroSmsEventMapper.class),
                    settingsService, heroSmsClient, mock(HeroSmsThrottle.class), cardService, cardMapper,
                    adminMapper, tokenUtil);

            Map<String, Object> result = service.generateImportedLink("act-1", "+17135845187", "ot", "3", 30, "847900");

            assertEquals(20L, result.get("linkId"));
            assertEquals("CARD-1", result.get("cardKey"));
            verify(attemptMapper).markReceiving(30L, "act-1", "+17135845187");
            verify(attemptMapper).finishSuccess(30L, "847900", "847900", 0, "MANUAL_IMPORT", 0);
            verify(linkMapper).setCurrentAttempt(20L, 30L);
            verify(linkMapper).markUsed(20L);
            verify(heroSmsClient, never()).getNumber(any(), any(), any());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void generateImportedLinkWithoutSmsCodeRecordsExistingSmsCodeAsIgnoredBaseline() {
        HeroSmsLinkMapper linkMapper = mock(HeroSmsLinkMapper.class);
        HeroSmsAttemptMapper attemptMapper = mock(HeroSmsAttemptMapper.class);
        HeroSmsEventMapper eventMapper = mock(HeroSmsEventMapper.class);
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        CardService cardService = mock(CardService.class);
        CardMapper cardMapper = mock(CardMapper.class);
        AdminMapper adminMapper = mock(AdminMapper.class);
        PhoneSmsTokenUtil tokenUtil = mock(PhoneSmsTokenUtil.class);

        Admin admin = new Admin();
        admin.setId(1L);
        admin.setUsername("admin");
        Card generated = new Card();
        generated.setCardKey("CARD-1");
        Card persisted = new Card();
        persisted.setId(9L);
        persisted.setCardKey("CARD-1");

        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("admin", "n/a"));
        when(settingsService.getApiKey()).thenReturn("key");
        when(adminMapper.findByUsername("admin")).thenReturn(admin);
        when(cardService.createCards(1, "time", 30, 0, "web", "sha1", 0,
                "admin", 1L, "admin", null)).thenReturn(List.of(generated));
        when(cardMapper.findByCardKey("CARD-1")).thenReturn(persisted);
        when(tokenUtil.generateToken()).thenReturn("token-12345678");
        when(tokenUtil.hashToken("token-12345678")).thenReturn("hash");
        when(linkMapper.insert(eq(9L), eq("hash"), eq("12345678"), any(LocalDateTime.class), eq(30))).thenReturn(20L);
        when(attemptMapper.insert(20L, "ot", "3", "manual-import")).thenReturn(30L);
        when(heroSmsClient.getStatus("key", "act-1")).thenReturn(HeroSmsResponse.code("STATUS_OK:126999", "126999"));
        when(heroSmsClient.reactivate("key", "act-1"))
                .thenReturn(HeroSmsResponse.number(
                        "{\"activationId\":\"act-2\",\"phoneNumber\":\"+17135845187\"}",
                        "act-2",
                        "+17135845187"));

        try {
            HeroSmsService service = newService(linkMapper, attemptMapper, eventMapper,
                    settingsService, heroSmsClient, mock(HeroSmsThrottle.class), cardService, cardMapper,
                    adminMapper, tokenUtil);

            Map<String, Object> result = service.generateImportedLink("act-1", "+17135845187", "ot", "3", 30, "");

            assertEquals(20L, result.get("linkId"));
            verify(attemptMapper).markReceiving(30L, "act-1", "+17135845187");
            verify(attemptMapper).markIgnoredSmsCode(30L, "126999");
            verify(eventMapper).insert(30L, "SNAPSHOT_EXISTING_SMS_CODE", "126999", 0);
            verify(heroSmsClient).reactivate("key", "act-1");
            verify(attemptMapper).markReceiving(30L, "act-2", "+17135845187");
            verify(eventMapper).insert(eq(30L), eq("REACTIVATE_SMS"), eq("{\"activationId\":\"act-2\",\"phoneNumber\":\"+17135845187\"}"), anyLong());
            verify(linkMapper).startReceiving(20L);
            verify(attemptMapper, never()).finishSuccess(eq(30L), any(), any(), anyInt(), any(), anyInt());
            verify(linkMapper, never()).markUsed(20L);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void generateImportedLinkRejectsNumberWhenRequestingAnotherSmsFailsAfterOldCodeSnapshot() {
        HeroSmsLinkMapper linkMapper = mock(HeroSmsLinkMapper.class);
        HeroSmsAttemptMapper attemptMapper = mock(HeroSmsAttemptMapper.class);
        HeroSmsEventMapper eventMapper = mock(HeroSmsEventMapper.class);
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        CardService cardService = mock(CardService.class);
        CardMapper cardMapper = mock(CardMapper.class);
        AdminMapper adminMapper = mock(AdminMapper.class);
        PhoneSmsTokenUtil tokenUtil = mock(PhoneSmsTokenUtil.class);

        Admin admin = new Admin();
        admin.setId(1L);
        admin.setUsername("admin");
        Card generated = new Card();
        generated.setCardKey("CARD-1");
        Card persisted = new Card();
        persisted.setId(9L);
        persisted.setCardKey("CARD-1");

        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("admin", "n/a"));
        when(settingsService.getApiKey()).thenReturn("key");
        when(adminMapper.findByUsername("admin")).thenReturn(admin);
        when(cardService.createCards(1, "time", 30, 0, "web", "sha1", 0,
                "admin", 1L, "admin", null)).thenReturn(List.of(generated));
        when(cardMapper.findByCardKey("CARD-1")).thenReturn(persisted);
        when(tokenUtil.generateToken()).thenReturn("token-12345678");
        when(tokenUtil.hashToken("token-12345678")).thenReturn("hash");
        when(linkMapper.insert(eq(9L), eq("hash"), eq("12345678"), any(LocalDateTime.class), eq(30))).thenReturn(20L);
        when(attemptMapper.insert(20L, "ot", "3", "manual-import")).thenReturn(30L);
        when(heroSmsClient.getStatus("key", "act-1")).thenReturn(HeroSmsResponse.code("STATUS_OK:126999", "126999"));
        when(heroSmsClient.reactivate("key", "act-1")).thenReturn(HeroSmsResponse.error("BAD_STATUS", "BAD_STATUS"));

        try {
            HeroSmsService service = newService(linkMapper, attemptMapper, eventMapper,
                    settingsService, heroSmsClient, mock(HeroSmsThrottle.class), cardService, cardMapper,
                    adminMapper, tokenUtil);

            RuntimeException error = assertThrows(RuntimeException.class,
                    () -> service.generateImportedLink("act-1", "+17135845187", "ot", "3", 30, ""));

            assertEquals("HeroSMS 已购号码无法请求下一条短信: BAD_STATUS，请换一个仍在号码库 active-list 中的号码", error.getMessage());
            verify(attemptMapper).markIgnoredSmsCode(30L, "126999");
            verify(eventMapper).insert(eq(30L), eq("REACTIVATE_SMS_ERROR"), eq("BAD_STATUS"), anyLong());
            verify(linkMapper, never()).startReceiving(20L);
            verify(attemptMapper, never()).finishFailure(eq(30L), any(), any(), any(), anyInt(), any());
            verify(linkMapper, never()).markTerminal(eq(20L), any());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void importedReceivingAttemptPollsHeroSmsStatusFromAttemptStatus() {
        HeroSmsLinkMapper linkMapper = mock(HeroSmsLinkMapper.class);
        HeroSmsAttemptMapper attemptMapper = mock(HeroSmsAttemptMapper.class);
        HeroSmsEventMapper eventMapper = mock(HeroSmsEventMapper.class);
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        PhoneSmsTokenUtil tokenUtil = mock(PhoneSmsTokenUtil.class);

        HeroSmsLink link = new HeroSmsLink();
        link.setId(20L);
        link.setStatus("receiving");
        link.setCurrentAttemptId(30L);
        link.setExpiresAt(LocalDateTime.now().plusDays(1));

        HeroSmsAttempt attempt = new HeroSmsAttempt();
        attempt.setId(30L);
        attempt.setLinkId(20L);
        attempt.setStatus("receiving");
        attempt.setActivationId("act-1");
        attempt.setPhone("+17135845187");
        attempt.setServiceCode("ot");
        attempt.setCountryId("3");
        attempt.setPollCount(0);
        attempt.setIpAddress("manual-import");
        attempt.setStartedAt(LocalDateTime.now());

        when(tokenUtil.hashToken("token")).thenReturn("hash");
        when(linkMapper.findByTokenHash("hash")).thenReturn(link);
        when(attemptMapper.findById(30L)).thenReturn(attempt);
        when(settingsService.getApiKey()).thenReturn("key");
        when(heroSmsClient.getStatus("key", "act-1")).thenReturn(HeroSmsResponse.code("STATUS_OK:847900", "847900"));

        HeroSmsService service = newService(linkMapper, attemptMapper, eventMapper, settingsService,
                heroSmsClient, mock(HeroSmsThrottle.class), null, null, null, tokenUtil);

        service.getAttemptStatus("token", 30L);

        verify(heroSmsClient).getStatus("key", "act-1");
        verify(heroSmsClient, never()).getNumber(any(), any(), any());
        verify(eventMapper).insert(eq(30L), eq("GET_STATUS"), eq("STATUS_OK:847900"), anyLong());
        verify(attemptMapper).updatePollCount(30L, 1);
        verify(attemptMapper).finishSuccess(30L, "847900", "STATUS_OK:847900", 1, null, 0);
        verify(linkMapper).markUsed(20L);
        verify(heroSmsClient, never()).setStatus("key", "act-1", 6);
    }

    @Test
    void importedReceivingAttemptTimesOutBeforeProviderPoll() {
        HeroSmsLinkMapper linkMapper = mock(HeroSmsLinkMapper.class);
        HeroSmsAttemptMapper attemptMapper = mock(HeroSmsAttemptMapper.class);
        HeroSmsEventMapper eventMapper = mock(HeroSmsEventMapper.class);
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        PhoneSmsTokenUtil tokenUtil = mock(PhoneSmsTokenUtil.class);

        HeroSmsLink link = new HeroSmsLink();
        link.setId(20L);
        link.setStatus("receiving");
        link.setCurrentAttemptId(30L);
        link.setExpiresAt(LocalDateTime.now().plusDays(1));

        HeroSmsAttempt attempt = new HeroSmsAttempt();
        attempt.setId(30L);
        attempt.setLinkId(20L);
        attempt.setStatus("receiving");
        attempt.setProviderOrderType("activation");
        attempt.setActivationId("act-1");
        attempt.setPhone("+17135845187");
        attempt.setServiceCode("ot");
        attempt.setCountryId("3");
        attempt.setPollCount(4);
        attempt.setIpAddress("manual-import");
        attempt.setStartedAt(LocalDateTime.now().minusSeconds(1300));

        when(tokenUtil.hashToken("token")).thenReturn("hash");
        when(linkMapper.findByTokenHash("hash")).thenReturn(link);
        when(linkMapper.findById(20L)).thenReturn(link);
        when(attemptMapper.findById(30L)).thenReturn(attempt);

        HeroSmsService service = newService(linkMapper, attemptMapper, eventMapper, settingsService,
                heroSmsClient, mock(HeroSmsThrottle.class), null, null, null, tokenUtil);

        service.getAttemptStatus("token", 30L);

        verify(attemptMapper).finishFailure(eq(30L), eq("timeout"), any(), eq("TIMEOUT"), eq(5), eq(null));
        verify(linkMapper).markTerminal(20L, "timeout");
        verify(heroSmsClient, never()).getStatus(any(), any());
        verify(settingsService, never()).getApiKey();
    }

    @Test
    void cleanupStaleReceivingActivationAttemptsTimesOutOnlyActivationAttempts() {
        HeroSmsLinkMapper linkMapper = mock(HeroSmsLinkMapper.class);
        HeroSmsAttemptMapper attemptMapper = mock(HeroSmsAttemptMapper.class);
        HeroSmsEventMapper eventMapper = mock(HeroSmsEventMapper.class);
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        PhoneSmsTokenUtil tokenUtil = mock(PhoneSmsTokenUtil.class);

        HeroSmsAttempt activation = new HeroSmsAttempt();
        activation.setId(30L);
        activation.setLinkId(20L);
        activation.setStatus("receiving");
        activation.setProviderOrderType("activation");
        activation.setPollCount(2);
        activation.setStartedAt(LocalDateTime.now().minusSeconds(1300));

        HeroSmsAttempt rent = new HeroSmsAttempt();
        rent.setId(31L);
        rent.setLinkId(21L);
        rent.setStatus("receiving");
        rent.setProviderOrderType("rent");
        rent.setPollCount(2);
        rent.setStartedAt(LocalDateTime.now().minusSeconds(1300));

        HeroSmsLink link = new HeroSmsLink();
        link.setId(20L);
        link.setStatus("receiving");

        when(attemptMapper.findStaleReceivingActivationAttempts(any(LocalDateTime.class), eq(100)))
                .thenReturn(List.of(activation, rent));
        when(linkMapper.findById(20L)).thenReturn(link);

        HeroSmsService service = newService(linkMapper, attemptMapper, eventMapper, settingsService,
                heroSmsClient, mock(HeroSmsThrottle.class), null, null, null, tokenUtil);

        service.cleanupStaleReceivingActivationAttempts();

        verify(attemptMapper).finishFailure(eq(30L), eq("timeout"), any(), eq("TIMEOUT"), eq(3), eq(null));
        verify(linkMapper).markTerminal(20L, "timeout");
        verify(attemptMapper, never()).finishFailure(eq(31L), any(), any(), any(), anyInt(), any());
        verify(linkMapper, never()).findById(21L);
    }

    @Test
    void importedReceivingAttemptIgnoresSmsCodeMatchingBaseline() {
        HeroSmsLinkMapper linkMapper = mock(HeroSmsLinkMapper.class);
        HeroSmsAttemptMapper attemptMapper = mock(HeroSmsAttemptMapper.class);
        HeroSmsEventMapper eventMapper = mock(HeroSmsEventMapper.class);
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        PhoneSmsTokenUtil tokenUtil = mock(PhoneSmsTokenUtil.class);

        HeroSmsLink link = new HeroSmsLink();
        link.setId(20L);
        link.setStatus("receiving");
        link.setCurrentAttemptId(30L);
        link.setExpiresAt(LocalDateTime.now().plusDays(1));

        HeroSmsAttempt attempt = new HeroSmsAttempt();
        attempt.setId(30L);
        attempt.setLinkId(20L);
        attempt.setStatus("receiving");
        attempt.setActivationId("act-1");
        attempt.setPhone("+17135845187");
        attempt.setServiceCode("ot");
        attempt.setCountryId("3");
        attempt.setPollCount(0);
        attempt.setIpAddress("manual-import");
        attempt.setIgnoredSmsCode("126999");
        attempt.setStartedAt(LocalDateTime.now());

        when(tokenUtil.hashToken("token")).thenReturn("hash");
        when(linkMapper.findByTokenHash("hash")).thenReturn(link);
        when(attemptMapper.findById(30L)).thenReturn(attempt);
        when(settingsService.getApiKey()).thenReturn("key");
        when(heroSmsClient.getStatus("key", "act-1")).thenReturn(HeroSmsResponse.code("STATUS_OK:126999", "126999"));

        HeroSmsService service = newService(linkMapper, attemptMapper, eventMapper, settingsService,
                heroSmsClient, mock(HeroSmsThrottle.class), null, null, null, tokenUtil);

        service.getAttemptStatus("token", 30L);

        verify(attemptMapper).updatePollCount(30L, 1);
        verify(eventMapper).insert(eq(30L), eq("IGNORE_STALE_SMS_CODE"), eq("126999"), eq(0L));
        verify(attemptMapper, never()).finishSuccess(eq(30L), any(), any(), anyInt(), any(), anyInt());
        verify(linkMapper, never()).markUsed(20L);
    }

    @Test
    void missingConfigDoesNotConsumeActivationOrMoveLinkToError() {
        HeroSmsLinkMapper linkMapper = mock(HeroSmsLinkMapper.class);
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsThrottle throttle = mock(HeroSmsThrottle.class);
        PhoneSmsTokenUtil tokenUtil = mock(PhoneSmsTokenUtil.class);

        HeroSmsLink link = new HeroSmsLink();
        link.setId(7L);
        link.setStatus("pending");
        link.setExpiresAt(LocalDateTime.now().plusDays(1));

        when(tokenUtil.hashToken("token")).thenReturn("hash");
        when(linkMapper.findByTokenHash("hash")).thenReturn(link);
        when(settingsService.getApiKey()).thenReturn(null);

        HeroSmsService service = new HeroSmsService(
                linkMapper,
                mock(HeroSmsAttemptMapper.class),
                mock(HeroSmsEventMapper.class),
                settingsService,
                mock(HeroSmsClient.class),
                throttle,
                null,
                null,
                null,
                tokenUtil,
                null,
                8,
                168,
                1200,
                3,
                120,
                10,
                1,
                1,
                10);

        assertThrows(RuntimeException.class, () -> service.startAttempt("token", "127.0.0.1"));

        verify(throttle, never()).tryAcquireActivation();
        verify(linkMapper, never()).startReceiving(7L);
        verify(linkMapper, never()).markTerminal(7L, "error");
    }

    @Test
    void linkInfoSeparatesPhoneCountryCodeFromLocalNumber() {
        HeroSmsLinkMapper linkMapper = mock(HeroSmsLinkMapper.class);
        HeroSmsAttemptMapper attemptMapper = mock(HeroSmsAttemptMapper.class);
        PhoneSmsTokenUtil tokenUtil = mock(PhoneSmsTokenUtil.class);

        HeroSmsLink link = new HeroSmsLink();
        link.setId(20L);
        link.setStatus("used");
        link.setCurrentAttemptId(30L);
        link.setExpiresAt(LocalDateTime.now().plusDays(1));

        HeroSmsAttempt attempt = new HeroSmsAttempt();
        attempt.setId(30L);
        attempt.setStatus("used");
        attempt.setPhone("447898135245");
        attempt.setCountryId("16");

        when(tokenUtil.hashToken("token")).thenReturn("hash");
        when(linkMapper.findByTokenHash("hash")).thenReturn(link);
        when(attemptMapper.findById(30L)).thenReturn(attempt);

        HeroSmsService service = newService(linkMapper, attemptMapper, mock(HeroSmsEventMapper.class),
                mock(HeroSmsSettingsService.class), mock(HeroSmsClient.class), mock(HeroSmsThrottle.class),
                null, null, null, tokenUtil);

        Map<String, Object> result = service.getLinkInfo("token");

        assertEquals("447898135245", result.get("phone"));
        assertEquals("+44", result.get("phoneCountryCode"));
        assertEquals("7898135245", result.get("phoneLocalNumber"));
    }

    @Test
    void startAttemptRentsSevenDayNumberAndReturnsExpiry() {
        HeroSmsLinkMapper linkMapper = mock(HeroSmsLinkMapper.class);
        HeroSmsAttemptMapper attemptMapper = mock(HeroSmsAttemptMapper.class);
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        PhoneSmsTokenUtil tokenUtil = mock(PhoneSmsTokenUtil.class);

        LocalDateTime rentExpiresAt = LocalDateTime.parse("2026-05-09T18:30:00");
        HeroSmsLink pending = new HeroSmsLink();
        pending.setId(20L);
        pending.setStatus("pending");
        pending.setExpiresAt(LocalDateTime.now().plusDays(1));

        HeroSmsLink receiving = new HeroSmsLink();
        receiving.setId(20L);
        receiving.setStatus("receiving");
        receiving.setCurrentAttemptId(30L);
        receiving.setExpiresAt(LocalDateTime.now().plusDays(1));

        HeroSmsAttempt attempt = new HeroSmsAttempt();
        attempt.setId(30L);
        attempt.setStatus("receiving");
        attempt.setProviderOrderType("rent");
        attempt.setProviderOrderId("1049");
        attempt.setActivationId("1049");
        attempt.setPhone("447898135245");
        attempt.setCountryId("16");
        attempt.setRentExpiresAt(rentExpiresAt);
        attempt.setStartedAt(LocalDateTime.now());

        when(tokenUtil.hashToken("token")).thenReturn("hash");
        when(linkMapper.findByTokenHash("hash")).thenReturn(pending);
        when(settingsService.getApiKey()).thenReturn("key");
        when(settingsService.getServiceCode()).thenReturn("ot");
        when(settingsService.getCountryId()).thenReturn("16");
        when(linkMapper.startReceiving(20L)).thenReturn(1);
        when(attemptMapper.insert(20L, "ot", "16", "127.0.0.1")).thenReturn(30L);
        when(heroSmsClient.getWebOffers("ot", "16")).thenReturn(webOffer("ot", 8, "0.25"));
        when(heroSmsClient.rentNumber("key", "ot", "16", 168))
                .thenReturn(HeroSmsResponse.rentNumber("raw", "1049", "447898135245", "2026-05-09T18:30:00"));
        when(linkMapper.findById(20L)).thenReturn(receiving);
        when(attemptMapper.findById(30L)).thenReturn(attempt);

        HeroSmsService service = newService(linkMapper, attemptMapper, mock(HeroSmsEventMapper.class), settingsService,
                heroSmsClient, new HeroSmsThrottle(100, 10), null, null, null, tokenUtil);

        Map<String, Object> result = service.startAttempt("token", "127.0.0.1");

        assertEquals("447898135245", result.get("phone"));
        assertEquals("+44", result.get("phoneCountryCode"));
        assertEquals("7898135245", result.get("phoneLocalNumber"));
        assertEquals("2026-05-09T18:30", result.get("rentExpiresAt"));
        assertEquals(168, result.get("rentHours"));
        assertEquals(168, result.get("configuredRentHours"));
        verify(attemptMapper).markRentReceiving(30L, "1049", "447898135245", rentExpiresAt);
        verify(heroSmsClient).getWebOffers("ot", "16");
        verify(heroSmsClient).rentNumber("key", "ot", "16", 168);
        verify(heroSmsClient, never()).getNumber(any(), any(), any());
    }

    @Test
    void startAttemptBuysShorterRentWhenSevenDayRentUnavailable() {
        HeroSmsLinkMapper linkMapper = mock(HeroSmsLinkMapper.class);
        HeroSmsAttemptMapper attemptMapper = mock(HeroSmsAttemptMapper.class);
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        PhoneSmsTokenUtil tokenUtil = mock(PhoneSmsTokenUtil.class);
        LocalDateTime rentExpiresAt = LocalDateTime.parse("2026-05-08T18:30:00");

        HeroSmsLink pending = new HeroSmsLink();
        pending.setId(20L);
        pending.setStatus("pending");
        pending.setExpiresAt(LocalDateTime.now().plusDays(1));

        HeroSmsLink receiving = new HeroSmsLink();
        receiving.setId(20L);
        receiving.setStatus("receiving");
        receiving.setCurrentAttemptId(30L);
        receiving.setExpiresAt(LocalDateTime.now().plusDays(1));

        HeroSmsAttempt attempt = new HeroSmsAttempt();
        attempt.setId(30L);
        attempt.setStatus("receiving");
        attempt.setProviderOrderType("rent");
        attempt.setProviderOrderId("1049");
        attempt.setActivationId("1049");
        attempt.setPhone("447898135245");
        attempt.setCountryId("16");
        attempt.setRentExpiresAt(rentExpiresAt);
        attempt.setStartedAt(LocalDateTime.now());

        when(tokenUtil.hashToken("token")).thenReturn("hash");
        when(linkMapper.findByTokenHash("hash")).thenReturn(pending);
        when(settingsService.getApiKey()).thenReturn("key");
        when(settingsService.getServiceCode()).thenReturn("ot");
        when(settingsService.getCountryId()).thenReturn("16");
        when(linkMapper.startReceiving(20L)).thenReturn(1);
        when(attemptMapper.insert(20L, "ot", "16", "127.0.0.1")).thenReturn(30L);
        when(heroSmsClient.getWebOffers("ot", "16")).thenReturn(webOfferWithoutSevenDayRent("ot"));
        when(heroSmsClient.rentNumber("key", "ot", "16", 144))
                .thenReturn(HeroSmsResponse.rentNumber("raw", "1049", "447898135245", "2026-05-08T18:30:00"));
        when(linkMapper.findById(20L)).thenReturn(receiving);
        when(attemptMapper.findById(30L)).thenReturn(attempt);

        HeroSmsService service = newService(linkMapper, attemptMapper, mock(HeroSmsEventMapper.class), settingsService,
                heroSmsClient, new HeroSmsThrottle(100, 10), null, null, null, tokenUtil);

        Map<String, Object> result = service.startAttempt("token", "127.0.0.1");

        assertEquals("447898135245", result.get("phone"));
        assertEquals(144, result.get("rentHours"));
        assertEquals(168, result.get("configuredRentHours"));
        verify(heroSmsClient).rentNumber("key", "ot", "16", 144);
        verify(attemptMapper).markRentReceiving(30L, "1049", "447898135245", rentExpiresAt);
    }

    @Test
    void startAttemptRetriesAvailableRentHoursDescendingAfterNoNumbers() {
        HeroSmsLinkMapper linkMapper = mock(HeroSmsLinkMapper.class);
        HeroSmsAttemptMapper attemptMapper = mock(HeroSmsAttemptMapper.class);
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        PhoneSmsTokenUtil tokenUtil = mock(PhoneSmsTokenUtil.class);
        LocalDateTime rentExpiresAt = LocalDateTime.parse("2026-05-07T18:30:00");

        HeroSmsLink pending = new HeroSmsLink();
        pending.setId(20L);
        pending.setStatus("pending");
        pending.setExpiresAt(LocalDateTime.now().plusDays(1));

        HeroSmsLink receiving = new HeroSmsLink();
        receiving.setId(20L);
        receiving.setStatus("receiving");
        receiving.setCurrentAttemptId(30L);
        receiving.setExpiresAt(LocalDateTime.now().plusDays(1));

        HeroSmsAttempt attempt = new HeroSmsAttempt();
        attempt.setId(30L);
        attempt.setStatus("receiving");
        attempt.setProviderOrderType("rent");
        attempt.setProviderOrderId("1049");
        attempt.setActivationId("1049");
        attempt.setPhone("447898135245");
        attempt.setCountryId("16");
        attempt.setRentExpiresAt(rentExpiresAt);
        attempt.setStartedAt(LocalDateTime.now());

        when(tokenUtil.hashToken("token")).thenReturn("hash");
        when(linkMapper.findByTokenHash("hash")).thenReturn(pending);
        when(settingsService.getApiKey()).thenReturn("key");
        when(settingsService.getServiceCode()).thenReturn("ot");
        when(settingsService.getCountryId()).thenReturn("16");
        when(linkMapper.startReceiving(20L)).thenReturn(1);
        when(attemptMapper.insert(20L, "ot", "16", "127.0.0.1")).thenReturn(30L);
        when(heroSmsClient.getWebOffers("ot", "16")).thenReturn(webOfferWithRentHours("ot", 120, 168, 144));
        when(heroSmsClient.rentNumber("key", "ot", "16", 168))
                .thenReturn(HeroSmsResponse.error("NO_NUMBERS", "NO_NUMBERS"));
        when(heroSmsClient.rentNumber("key", "ot", "16", 144))
                .thenReturn(HeroSmsResponse.rentNumber("raw", "1049", "447898135245", "2026-05-07T18:30:00"));
        when(linkMapper.findById(20L)).thenReturn(receiving);
        when(attemptMapper.findById(30L)).thenReturn(attempt);

        HeroSmsService service = newService(linkMapper, attemptMapper, mock(HeroSmsEventMapper.class), settingsService,
                heroSmsClient, new HeroSmsThrottle(100, 10), null, null, null, tokenUtil);

        Map<String, Object> result = service.startAttempt("token", "127.0.0.1");

        assertEquals("447898135245", result.get("phone"));
        assertEquals(144, result.get("rentHours"));
        assertEquals(168, result.get("configuredRentHours"));
        InOrder rentOrder = inOrder(heroSmsClient);
        rentOrder.verify(heroSmsClient).rentNumber("key", "ot", "16", 168);
        rentOrder.verify(heroSmsClient).rentNumber("key", "ot", "16", 144);
        verify(heroSmsClient, never()).rentNumber("key", "ot", "16", 120);
        verify(attemptMapper).markRentReceiving(30L, "1049", "447898135245", rentExpiresAt);
    }

    @Test
    void startAttemptMarksTimeoutWhenEveryAvailableRentHourHasNoNumbers() {
        HeroSmsLinkMapper linkMapper = mock(HeroSmsLinkMapper.class);
        HeroSmsAttemptMapper attemptMapper = mock(HeroSmsAttemptMapper.class);
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        PhoneSmsTokenUtil tokenUtil = mock(PhoneSmsTokenUtil.class);

        HeroSmsLink pending = new HeroSmsLink();
        pending.setId(20L);
        pending.setStatus("pending");
        pending.setExpiresAt(LocalDateTime.now().plusDays(1));

        when(tokenUtil.hashToken("token")).thenReturn("hash");
        when(linkMapper.findByTokenHash("hash")).thenReturn(pending);
        when(settingsService.getApiKey()).thenReturn("key");
        when(settingsService.getServiceCode()).thenReturn("ot");
        when(settingsService.getCountryId()).thenReturn("16");
        when(linkMapper.startReceiving(20L)).thenReturn(1);
        when(attemptMapper.insert(20L, "ot", "16", "127.0.0.1")).thenReturn(30L);
        when(heroSmsClient.getWebOffers("ot", "16")).thenReturn(webOfferWithRentHours("ot", 96, 168, 144, 120));
        when(heroSmsClient.rentNumber(eq("key"), eq("ot"), eq("16"), anyInt()))
                .thenReturn(HeroSmsResponse.error("NO_NUMBERS", "NO_NUMBERS"));

        HeroSmsService service = newService(linkMapper, attemptMapper, mock(HeroSmsEventMapper.class), settingsService,
                heroSmsClient, new HeroSmsThrottle(100, 10), null, null, null, tokenUtil);

        HeroSmsPublicException error = assertThrows(HeroSmsPublicException.class,
                () -> service.startAttempt("token", "127.0.0.1"));

        assertEquals("NO_NUMBERS", error.getErrorCode());
        InOrder rentOrder = inOrder(heroSmsClient);
        rentOrder.verify(heroSmsClient).rentNumber("key", "ot", "16", 168);
        rentOrder.verify(heroSmsClient).rentNumber("key", "ot", "16", 144);
        rentOrder.verify(heroSmsClient).rentNumber("key", "ot", "16", 120);
        rentOrder.verify(heroSmsClient).rentNumber("key", "ot", "16", 96);
        verify(attemptMapper).finishFailure(eq(30L), eq("timeout"), any(), eq("NO_NUMBERS"), eq(0), eq(null));
        verify(linkMapper).markTerminal(20L, "timeout");
        verify(linkMapper, never()).markTerminal(20L, "error");
        verify(attemptMapper, never()).markRentReceiving(any(), any(), any(), any());
    }

    @Test
    void startAttemptMarksNoNumbersAsTimeoutSoLinkCanRetry() {
        HeroSmsLinkMapper linkMapper = mock(HeroSmsLinkMapper.class);
        HeroSmsAttemptMapper attemptMapper = mock(HeroSmsAttemptMapper.class);
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        PhoneSmsTokenUtil tokenUtil = mock(PhoneSmsTokenUtil.class);

        HeroSmsLink pending = new HeroSmsLink();
        pending.setId(20L);
        pending.setStatus("pending");
        pending.setExpiresAt(LocalDateTime.now().plusDays(1));

        when(tokenUtil.hashToken("token")).thenReturn("hash");
        when(linkMapper.findByTokenHash("hash")).thenReturn(pending);
        when(settingsService.getApiKey()).thenReturn("key");
        when(settingsService.getServiceCode()).thenReturn("ot");
        when(settingsService.getCountryId()).thenReturn("16");
        when(linkMapper.startReceiving(20L)).thenReturn(1);
        when(attemptMapper.insert(20L, "ot", "16", "127.0.0.1")).thenReturn(30L);
        when(heroSmsClient.getWebOffers("ot", "16")).thenReturn(webOffer("ot", 0, "0.25"));

        HeroSmsService service = newService(linkMapper, attemptMapper, mock(HeroSmsEventMapper.class), settingsService,
                heroSmsClient, new HeroSmsThrottle(100, 10), null, null, null, tokenUtil);

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.startAttempt("token", "127.0.0.1"));

        assertTrue(error.getMessage().contains("HeroSMS 暂无可用号码"));
        verify(attemptMapper).finishFailure(eq(30L), eq("timeout"), any(), eq("NO_NUMBERS"), eq(0), eq(null));
        verify(linkMapper).markTerminal(20L, "timeout");
        verify(linkMapper, never()).markTerminal(20L, "error");
        verify(heroSmsClient, never()).rentNumber(any(), any(), any(), anyInt());
    }

    @Test
    void startAttemptDoesNotGuessAlternateRentDurationAfterBadDuration() {
        HeroSmsLinkMapper linkMapper = mock(HeroSmsLinkMapper.class);
        HeroSmsAttemptMapper attemptMapper = mock(HeroSmsAttemptMapper.class);
        HeroSmsEventMapper eventMapper = mock(HeroSmsEventMapper.class);
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        PhoneSmsTokenUtil tokenUtil = mock(PhoneSmsTokenUtil.class);

        HeroSmsLink pending = new HeroSmsLink();
        pending.setId(20L);
        pending.setStatus("pending");
        pending.setExpiresAt(LocalDateTime.now().plusDays(1));

        when(tokenUtil.hashToken("token")).thenReturn("hash");
        when(linkMapper.findByTokenHash("hash")).thenReturn(pending);
        when(settingsService.getApiKey()).thenReturn("key");
        when(settingsService.getServiceCode()).thenReturn("ot");
        when(settingsService.getCountryId()).thenReturn("16");
        when(linkMapper.startReceiving(20L)).thenReturn(1);
        when(attemptMapper.insert(20L, "ot", "16", "127.0.0.1")).thenReturn(30L);
        when(heroSmsClient.getWebOffers("ot", "16")).thenReturn(webOfferWithRentHours("ot", 168, 144));
        when(heroSmsClient.rentNumber("key", "ot", "16", 168))
                .thenReturn(HeroSmsResponse.error("{\"title\":\"BAD_DURATION\"}", "BAD_DURATION"));

        HeroSmsService service = newService(linkMapper, attemptMapper, eventMapper, settingsService,
                heroSmsClient, new HeroSmsThrottle(100, 10), null, null, null, tokenUtil);

        HeroSmsPublicException error = assertThrows(HeroSmsPublicException.class,
                () -> service.startAttempt("token", "127.0.0.1"));

        assertEquals("BAD_DURATION", error.getErrorCode());
        verify(heroSmsClient).rentNumber("key", "ot", "16", 168);
        verify(heroSmsClient, never()).rentNumber("key", "ot", "16", 144);
        verify(heroSmsClient, never()).continueRentNumber("key", "1049", 144);
        verify(heroSmsClient, never()).setStatus("key", "1049", 8);
        verify(attemptMapper).finishFailure(eq(30L), eq("error"), any(), eq("BAD_DURATION"), eq(0), eq(null));
        verify(linkMapper).markTerminal(20L, "error");
        verify(eventMapper).insert(eq(30L), eq("GET_RENT_NUMBER_CONTEXT"), eq("action=getRentNumber&service=ot&country=16&duration=168"), eq(0L));
    }

    @Test
    void receivingRentAttemptPollsRentStatusAndFinishesRentOnSms() {
        HeroSmsLinkMapper linkMapper = mock(HeroSmsLinkMapper.class);
        HeroSmsAttemptMapper attemptMapper = mock(HeroSmsAttemptMapper.class);
        HeroSmsEventMapper eventMapper = mock(HeroSmsEventMapper.class);
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        PhoneSmsTokenUtil tokenUtil = mock(PhoneSmsTokenUtil.class);

        HeroSmsLink link = new HeroSmsLink();
        link.setId(20L);
        link.setStatus("receiving");
        link.setCurrentAttemptId(30L);
        link.setExpiresAt(LocalDateTime.now().plusDays(1));

        HeroSmsAttempt attempt = new HeroSmsAttempt();
        attempt.setId(30L);
        attempt.setLinkId(20L);
        attempt.setStatus("receiving");
        attempt.setProviderOrderType("rent");
        attempt.setProviderOrderId("1049");
        attempt.setActivationId("1049");
        attempt.setPhone("447898135245");
        attempt.setCountryId("44");
        attempt.setPollCount(0);
        attempt.setStartedAt(LocalDateTime.now());
        attempt.setRentExpiresAt(LocalDateTime.now().plusDays(7));

        when(tokenUtil.hashToken("token")).thenReturn("hash");
        when(linkMapper.findByTokenHash("hash")).thenReturn(link);
        when(attemptMapper.findById(30L)).thenReturn(attempt);
        when(settingsService.getApiKey()).thenReturn("key");
        when(heroSmsClient.getStatus("key", "1049"))
                .thenReturn(HeroSmsResponse.code("STATUS_OK:190272", "190272"));
        when(heroSmsClient.getFullSms("key", "1049"))
                .thenReturn(HeroSmsResponse.code("FULL_SMS:[Tencent] 190272 腾讯视频验证码。60秒内有效", "190272", "[Tencent] 190272 腾讯视频验证码。60秒内有效"));
        when(linkMapper.findById(20L)).thenReturn(link);

        HeroSmsService service = newService(linkMapper, attemptMapper, eventMapper, settingsService,
                heroSmsClient, new HeroSmsThrottle(100, 10), null, null, null, tokenUtil);

        service.getAttemptStatus("token", 30L);

        verify(heroSmsClient).getStatus("key", "1049");
        verify(heroSmsClient).getFullSms("key", "1049");
        verify(heroSmsClient, never()).setStatus("key", "1049", 6);
        verify(eventMapper).insert(eq(30L), eq("GET_STATUS"), eq("STATUS_OK:190272"), anyLong());
        verify(eventMapper).insert(eq(30L), eq("GET_FULL_SMS"), eq("FULL_SMS:[Tencent] 190272 腾讯视频验证码。60秒内有效"), anyLong());
        verify(attemptMapper).updatePollCount(30L, 1);
        verify(attemptMapper).finishSuccess(30L, "190272", "[Tencent] 190272 腾讯视频验证码。60秒内有效", 1, null, 0);
        verify(linkMapper).markUsed(20L);
    }

    @Test
    void receivingRentAttemptChecksActiveListEveryThirdWaitCodePoll() {
        HeroSmsLinkMapper linkMapper = mock(HeroSmsLinkMapper.class);
        HeroSmsAttemptMapper attemptMapper = mock(HeroSmsAttemptMapper.class);
        HeroSmsEventMapper eventMapper = mock(HeroSmsEventMapper.class);
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        PhoneSmsTokenUtil tokenUtil = mock(PhoneSmsTokenUtil.class);

        HeroSmsLink link = new HeroSmsLink();
        link.setId(20L);
        link.setStatus("receiving");
        link.setCurrentAttemptId(30L);
        link.setExpiresAt(LocalDateTime.now().plusDays(1));

        HeroSmsAttempt attempt = new HeroSmsAttempt();
        attempt.setId(30L);
        attempt.setLinkId(20L);
        attempt.setStatus("receiving");
        attempt.setProviderOrderType("rent");
        attempt.setProviderOrderId("336817048");
        attempt.setActivationId("336817048");
        attempt.setPhone("447346364996");
        attempt.setServiceCode("ot");
        attempt.setCountryId("16");
        attempt.setPollCount(2);
        attempt.setStartedAt(LocalDateTime.now());
        attempt.setRentExpiresAt(LocalDateTime.now().plusDays(7));

        when(tokenUtil.hashToken("token")).thenReturn("hash");
        when(linkMapper.findByTokenHash("hash")).thenReturn(link);
        when(attemptMapper.findById(30L)).thenReturn(attempt);
        when(settingsService.getApiKey()).thenReturn("key");
        when(heroSmsClient.getStatus("key", "336817048"))
                .thenReturn(HeroSmsResponse.pending("STATUS_WAIT_CODE"));
        when(heroSmsClient.getActiveActivations("key", 0, 100)).thenReturn(Map.of(
                "items", List.of(Map.of(
                        "rentId", "336817048",
                        "phone", "447346364996",
                        "smsCode", "552711",
                        "smsText", "Your code is 552711"
                )),
                "rawStatus", "success"
        ));
        when(linkMapper.findById(20L)).thenReturn(link);

        HeroSmsService service = newService(linkMapper, attemptMapper, eventMapper, settingsService,
                heroSmsClient, mock(HeroSmsThrottle.class), null, null, null, tokenUtil);

        service.getAttemptStatus("token", 30L);

        verify(attemptMapper).updatePollCount(30L, 3);
        verify(eventMapper).insert(eq(30L), eq("GET_ACTIVE_ACTIVATIONS_SMS"), any(), eq(0L));
        verify(attemptMapper).finishSuccess(30L, "552711", "Your code is 552711", 3, null, 0);
        verify(linkMapper).markUsed(20L);
        verify(heroSmsClient, never()).getFullSms("key", "336817048");
    }

    @Test
    void startAttemptRecordsExistingSmsCodeAsIgnoredBaseline() {
        HeroSmsLinkMapper linkMapper = mock(HeroSmsLinkMapper.class);
        HeroSmsAttemptMapper attemptMapper = mock(HeroSmsAttemptMapper.class);
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        PhoneSmsTokenUtil tokenUtil = mock(PhoneSmsTokenUtil.class);

        HeroSmsLink pending = new HeroSmsLink();
        pending.setId(20L);
        pending.setStatus("pending");
        pending.setExpiresAt(LocalDateTime.now().plusDays(1));

        HeroSmsLink receiving = new HeroSmsLink();
        receiving.setId(20L);
        receiving.setStatus("receiving");
        receiving.setCurrentAttemptId(30L);
        receiving.setExpiresAt(LocalDateTime.now().plusDays(1));

        HeroSmsAttempt attempt = new HeroSmsAttempt();
        attempt.setId(30L);
        attempt.setStatus("receiving");
        attempt.setProviderOrderType("rent");
        attempt.setProviderOrderId("1049");
        attempt.setActivationId("1049");
        attempt.setPhone("447898135245");
        attempt.setCountryId("16");
        attempt.setStartedAt(LocalDateTime.now());

        when(tokenUtil.hashToken("token")).thenReturn("hash");
        when(linkMapper.findByTokenHash("hash")).thenReturn(pending);
        when(settingsService.getApiKey()).thenReturn("key");
        when(settingsService.getServiceCode()).thenReturn("ot");
        when(settingsService.getCountryId()).thenReturn("16");
        when(linkMapper.startReceiving(20L)).thenReturn(1);
        when(attemptMapper.insert(20L, "ot", "16", "127.0.0.1")).thenReturn(30L);
        when(heroSmsClient.getWebOffers("ot", "16")).thenReturn(webOffer("ot", 8, "0.25"));
        when(heroSmsClient.rentNumber("key", "ot", "16", 168))
                .thenReturn(HeroSmsResponse.rentNumber("raw", "1049", "447898135245", "2026-05-09T18:30:00"));
        when(heroSmsClient.getStatus("key", "1049"))
                .thenReturn(HeroSmsResponse.code("STATUS_OK:126999", "126999", "126999 old sms"));
        when(linkMapper.findById(20L)).thenReturn(receiving);
        when(attemptMapper.findById(30L)).thenReturn(attempt);

        HeroSmsService service = newService(linkMapper, attemptMapper, mock(HeroSmsEventMapper.class), settingsService,
                heroSmsClient, new HeroSmsThrottle(100, 10), null, null, null, tokenUtil);

        Map<String, Object> result = service.startAttempt("token", "127.0.0.1");

        assertEquals("447898135245", result.get("phone"));
        verify(attemptMapper).markIgnoredSmsCode(30L, "126999");
        verify(attemptMapper, never()).finishSuccess(eq(30L), any(), any(), anyInt(), any(), anyInt());
    }

    @Test
    void startAttemptRecordsActiveListExistingSmsCodeAsIgnoredBaselineWhenStatusWaits() {
        HeroSmsLinkMapper linkMapper = mock(HeroSmsLinkMapper.class);
        HeroSmsAttemptMapper attemptMapper = mock(HeroSmsAttemptMapper.class);
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        PhoneSmsTokenUtil tokenUtil = mock(PhoneSmsTokenUtil.class);

        HeroSmsLink pending = new HeroSmsLink();
        pending.setId(20L);
        pending.setStatus("pending");
        pending.setExpiresAt(LocalDateTime.now().plusDays(1));

        HeroSmsLink receiving = new HeroSmsLink();
        receiving.setId(20L);
        receiving.setStatus("receiving");
        receiving.setCurrentAttemptId(30L);
        receiving.setExpiresAt(LocalDateTime.now().plusDays(1));

        HeroSmsAttempt attempt = new HeroSmsAttempt();
        attempt.setId(30L);
        attempt.setStatus("receiving");
        attempt.setProviderOrderType("rent");
        attempt.setProviderOrderId("1049");
        attempt.setActivationId("1049");
        attempt.setPhone("447898135245");
        attempt.setCountryId("16");
        attempt.setStartedAt(LocalDateTime.now());

        when(tokenUtil.hashToken("token")).thenReturn("hash");
        when(linkMapper.findByTokenHash("hash")).thenReturn(pending);
        when(settingsService.getApiKey()).thenReturn("key");
        when(settingsService.getServiceCode()).thenReturn("ot");
        when(settingsService.getCountryId()).thenReturn("16");
        when(linkMapper.startReceiving(20L)).thenReturn(1);
        when(attemptMapper.insert(20L, "ot", "16", "127.0.0.1")).thenReturn(30L);
        when(heroSmsClient.getWebOffers("ot", "16")).thenReturn(webOffer("ot", 8, "0.25"));
        when(heroSmsClient.rentNumber("key", "ot", "16", 168))
                .thenReturn(HeroSmsResponse.rentNumber("raw", "1049", "447898135245", "2026-05-09T18:30:00"));
        when(heroSmsClient.getStatus("key", "1049"))
                .thenReturn(HeroSmsResponse.pending("STATUS_WAIT_CODE"));
        when(heroSmsClient.getActiveActivations("key", 0, 100)).thenReturn(Map.of(
                "items", List.of(Map.of(
                        "rentId", "1049",
                        "phone", "447898135245",
                        "smsCode", "126999",
                        "smsText", "126999 old sms"
                )),
                "rawStatus", "success"
        ));
        when(linkMapper.findById(20L)).thenReturn(receiving);
        when(attemptMapper.findById(30L)).thenReturn(attempt);

        HeroSmsService service = newService(linkMapper, attemptMapper, mock(HeroSmsEventMapper.class), settingsService,
                heroSmsClient, new HeroSmsThrottle(100, 10), null, null, null, tokenUtil);

        Map<String, Object> result = service.startAttempt("token", "127.0.0.1");

        assertEquals("447898135245", result.get("phone"));
        verify(attemptMapper).markIgnoredSmsCode(30L, "126999");
        verify(attemptMapper, never()).finishSuccess(eq(30L), any(), any(), anyInt(), any(), anyInt());
    }

    @Test
    void receivingRentAttemptIgnoresSmsCodeMatchingBaseline() {
        HeroSmsLinkMapper linkMapper = mock(HeroSmsLinkMapper.class);
        HeroSmsAttemptMapper attemptMapper = mock(HeroSmsAttemptMapper.class);
        HeroSmsEventMapper eventMapper = mock(HeroSmsEventMapper.class);
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        PhoneSmsTokenUtil tokenUtil = mock(PhoneSmsTokenUtil.class);

        HeroSmsLink link = new HeroSmsLink();
        link.setId(20L);
        link.setStatus("receiving");
        link.setCurrentAttemptId(30L);
        link.setExpiresAt(LocalDateTime.now().plusDays(1));

        HeroSmsAttempt attempt = new HeroSmsAttempt();
        attempt.setId(30L);
        attempt.setLinkId(20L);
        attempt.setStatus("receiving");
        attempt.setProviderOrderType("rent");
        attempt.setProviderOrderId("1049");
        attempt.setActivationId("1049");
        attempt.setPhone("447898135245");
        attempt.setCountryId("16");
        attempt.setPollCount(0);
        attempt.setIgnoredSmsCode("126999");
        attempt.setStartedAt(LocalDateTime.now());

        when(tokenUtil.hashToken("token")).thenReturn("hash");
        when(linkMapper.findByTokenHash("hash")).thenReturn(link);
        when(attemptMapper.findById(30L)).thenReturn(attempt);
        when(linkMapper.findById(20L)).thenReturn(link);
        when(settingsService.getApiKey()).thenReturn("key");
        when(heroSmsClient.getStatus("key", "1049"))
                .thenReturn(HeroSmsResponse.code("STATUS_OK:126999", "126999", "126999 old sms"));

        HeroSmsService service = newService(linkMapper, attemptMapper, eventMapper, settingsService,
                heroSmsClient, new HeroSmsThrottle(100, 10), null, null, null, tokenUtil);

        Map<String, Object> result = service.getAttemptStatus("token", 30L);

        assertEquals("receiving", result.get("attemptStatus"));
        verify(eventMapper).insert(eq(30L), eq("IGNORE_STALE_SMS_CODE"), eq("126999"), eq(0L));
        verify(attemptMapper).updatePollCount(30L, 1);
        verify(attemptMapper, never()).finishSuccess(eq(30L), any(), any(), anyInt(), any(), anyInt());
        verify(linkMapper, never()).markUsed(20L);
    }

    @SuppressWarnings("unchecked")
    @Test
    void listPurchasedNumbersReadsHeroSmsRentListWithoutLocalStorage() {
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        when(settingsService.getApiKey()).thenReturn("key");
        when(heroSmsClient.getActiveActivations("key", 0, 100)).thenReturn(Map.of(
                "items", List.of(Map.of("rentId", "1049", "phone", "447898135245", "remainingTime", "152:00:00",
                        "source", "hero_sms_active", "smsCode", "392035", "smsText", "392035")),
                "rawStatus", "success"
        ));

        HeroSmsService service = newService(mock(HeroSmsLinkMapper.class), mock(HeroSmsAttemptMapper.class),
                mock(HeroSmsEventMapper.class), settingsService, heroSmsClient, mock(HeroSmsThrottle.class),
                null, null, null, mock(PhoneSmsTokenUtil.class));

        Map<String, Object> result = service.listPurchasedNumbers(1, 100);
        List<Map<String, Object>> items = (List<Map<String, Object>>) result.get("items");

        assertEquals("success", result.get("rawStatus"));
        assertEquals("1049", items.get(0).get("rentId"));
        assertEquals("447898135245", items.get(0).get("phone"));
        assertEquals("STATUS_OK:392035", items.get(0).get("activationStatusRaw"));
        assertEquals("SUCCESS", items.get(0).get("activationStatusType"));
        assertEquals(1, result.get("loadedCount"));
        assertEquals(false, result.get("hasNext"));
        assertEquals(1, result.get("total"));
        verify(heroSmsClient).getActiveActivations("key", 0, 100);
        verify(heroSmsClient, never()).getStatus(any(), any());
    }

    @Test
    void listPurchasedNumbersRequiresApiKey() {
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        when(settingsService.getApiKey()).thenReturn("");

        HeroSmsService service = newService(mock(HeroSmsLinkMapper.class), mock(HeroSmsAttemptMapper.class),
                mock(HeroSmsEventMapper.class), settingsService, mock(HeroSmsClient.class), mock(HeroSmsThrottle.class),
                null, null, null, mock(PhoneSmsTokenUtil.class));

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.listPurchasedNumbers(1, 100));

        assertEquals("未配置 HeroSMS API Key", error.getMessage());
    }

    @SuppressWarnings("unchecked")
    @Test
    void listPurchasedNumbersFiltersCanceledAndExpiredButKeepsActiveApiRows() {
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        when(settingsService.getApiKey()).thenReturn("key");
        when(heroSmsClient.getActiveActivations("key", 0, 100)).thenReturn(Map.of(
                "items", List.of(
                        Map.of("rentId", "cancelled", "phone", "447700900001", "remainingTime", "140:00:00", "status", "8"),
                        Map.of("rentId", "expired", "phone", "447700900002", "remainingTime", "0:00:00", "status", "6"),
                        Map.of("rentId", "active-ok", "phone", "447700900003", "remainingTime", "152:20:29",
                                "status", "6", "smsCode", "366637", "smsText", "366637 腾讯视频验证码"),
                        Map.of("rentId", "active-wait", "phone", "447700900004", "remainingTime", "153:08:51", "status", "1"),
                        Map.of("rentId", "status-error", "phone", "447700900005", "remainingTime", "153:00:00", "status", "4")
                ),
                "rawStatus", "success"
        ));

        HeroSmsService service = newService(mock(HeroSmsLinkMapper.class), mock(HeroSmsAttemptMapper.class),
                mock(HeroSmsEventMapper.class), settingsService, heroSmsClient, mock(HeroSmsThrottle.class),
                null, null, null, mock(PhoneSmsTokenUtil.class));

        Map<String, Object> result = service.listPurchasedNumbers(1, 10);
        List<Map<String, Object>> items = (List<Map<String, Object>>) result.get("items");

        assertEquals(3, items.size());
        assertEquals("active-ok", items.get(0).get("rentId"));
        assertEquals("STATUS_OK:366637 腾讯视频验证码", items.get(0).get("activationStatusRaw"));
        assertEquals("active-wait", items.get(1).get("rentId"));
        assertEquals("1", items.get(1).get("activationStatusCode"));
        assertEquals("status-error", items.get(2).get("rentId"));
        assertEquals("4", items.get(2).get("activationStatusCode"));
        assertEquals(3, result.get("total"));
        assertEquals(3, result.get("loadedCount"));
        assertEquals(false, result.get("hasNext"));
        verify(heroSmsClient).getActiveActivations("key", 0, 100);
        verify(heroSmsClient, never()).getStatus(any(), any());
    }

    @SuppressWarnings("unchecked")
    @Test
    void listPurchasedNumbersReturnsHasNextInsteadOfPretendingTrueTotal() {
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        when(settingsService.getApiKey()).thenReturn("key");
        List<Map<String, Object>> firstBatch = new java.util.ArrayList<>();
        for (int i = 0; i < 100; i++) {
            firstBatch.add(Map.of("rentId", "rent-" + i, "phone", "4477009" + i, "remainingTime", "152:00:00"));
        }
        when(heroSmsClient.getActiveActivations("key", 0, 100)).thenReturn(Map.of(
                "items", firstBatch,
                "rawStatus", "success"
        ));

        HeroSmsService service = newService(mock(HeroSmsLinkMapper.class), mock(HeroSmsAttemptMapper.class),
                mock(HeroSmsEventMapper.class), settingsService, heroSmsClient, mock(HeroSmsThrottle.class),
                null, null, null, mock(PhoneSmsTokenUtil.class));

        Map<String, Object> result = service.listPurchasedNumbers(1, 10);
        List<Map<String, Object>> items = (List<Map<String, Object>>) result.get("items");

        assertEquals(10, items.size());
        assertEquals(11, result.get("loadedCount"));
        assertEquals(true, result.get("hasNext"));
        assertEquals(11, result.get("total"));
        verify(heroSmsClient, never()).getStatus(any(), any());
    }

    @Test
    void resendPurchasedNumberReactivatesNumberWithDocumentedEndpoint() {
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        when(settingsService.getApiKey()).thenReturn("key");
        when(heroSmsClient.getStatus("key", "336039180"))
                .thenReturn(HeroSmsResponse.code("STATUS_OK:366637", "366637"));
        when(heroSmsClient.reactivate("key", "336039180"))
                .thenReturn(HeroSmsResponse.number(
                        "{\"activationId\":\"reactivated-1\",\"phoneNumber\":\"447700900000\"}",
                        "reactivated-1",
                        "447700900000"));

        HeroSmsService service = newService(mock(HeroSmsLinkMapper.class), mock(HeroSmsAttemptMapper.class),
                mock(HeroSmsEventMapper.class), settingsService, heroSmsClient, mock(HeroSmsThrottle.class),
                null, null, null, mock(PhoneSmsTokenUtil.class));

        Map<String, Object> result = service.resendPurchasedNumber("336039180", "6");

        assertEquals("{\"activationId\":\"reactivated-1\",\"phoneNumber\":\"447700900000\"}", result.get("raw"));
        assertEquals("reactivated-1", result.get("activationId"));
        assertEquals("447700900000", result.get("phone"));
        verify(heroSmsClient).getStatus("key", "336039180");
        verify(heroSmsClient).reactivate("key", "336039180");
    }

    @Test
    void resendPurchasedNumberFailsWhenApiKeyMissing() {
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        when(settingsService.getApiKey()).thenReturn("");

        HeroSmsService service = newService(mock(HeroSmsLinkMapper.class), mock(HeroSmsAttemptMapper.class),
                mock(HeroSmsEventMapper.class), settingsService, heroSmsClient, mock(HeroSmsThrottle.class),
                null, null, null, mock(PhoneSmsTokenUtil.class));

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.resendPurchasedNumber("336039180", "6"));

        assertEquals("未配置 HeroSMS API Key", error.getMessage());
        verify(heroSmsClient, never()).reactivate(any(), any());
    }

    @Test
    void resendPurchasedNumberReturnsProviderErrorClearly() {
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        when(settingsService.getApiKey()).thenReturn("key");
        when(heroSmsClient.getStatus("key", "336039180"))
                .thenReturn(HeroSmsResponse.code("STATUS_OK:366637", "366637"));
        when(heroSmsClient.reactivate("key", "336039180"))
                .thenReturn(HeroSmsResponse.error("BAD_STATUS", "BAD_STATUS"));

        HeroSmsService service = newService(mock(HeroSmsLinkMapper.class), mock(HeroSmsAttemptMapper.class),
                mock(HeroSmsEventMapper.class), settingsService, heroSmsClient, mock(HeroSmsThrottle.class),
                null, null, null, mock(PhoneSmsTokenUtil.class));

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.resendPurchasedNumber("336039180", "6"));

        assertEquals("HeroSMS 重新发送短信失败: BAD_STATUS", error.getMessage());
    }

    @Test
    void resendPurchasedNumberRejectsUnconfirmedProviderStatusWithoutCallingSetStatus() {
        for (String status : List.of("1", "3", "4", "8")) {
            HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
            HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
            when(settingsService.getApiKey()).thenReturn("key");
            when(heroSmsClient.getStatus("key", "336039180"))
                    .thenReturn(HeroSmsResponse.pending("STATUS_WAIT_CODE"));
            when(heroSmsClient.getActiveActivations("key", 0, 100))
                    .thenReturn(Map.of("items", List.of(), "rawStatus", "success"));

            HeroSmsService service = newService(mock(HeroSmsLinkMapper.class), mock(HeroSmsAttemptMapper.class),
                    mock(HeroSmsEventMapper.class), settingsService, heroSmsClient, mock(HeroSmsThrottle.class),
                    null, null, null, mock(PhoneSmsTokenUtil.class));

            RuntimeException error = assertThrows(RuntimeException.class,
                    () -> service.resendPurchasedNumber("336039180", status));

            assertEquals("当前状态不允许重新发送短信", error.getMessage());
            verify(heroSmsClient).getStatus("key", "336039180");
            verify(heroSmsClient, never()).reactivate(any(), any());
        }
    }

    @Test
    void resendPurchasedNumberDoesNotTrustForgedStatusOkRawStatus() {
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        when(settingsService.getApiKey()).thenReturn("key");
        when(heroSmsClient.getStatus("key", "336039180"))
                .thenReturn(HeroSmsResponse.pending("STATUS_WAIT_CODE"));
        when(heroSmsClient.getActiveActivations("key", 0, 100))
                .thenReturn(Map.of("items", List.of(), "rawStatus", "success"));

        HeroSmsService service = newService(mock(HeroSmsLinkMapper.class), mock(HeroSmsAttemptMapper.class),
                mock(HeroSmsEventMapper.class), settingsService, heroSmsClient, mock(HeroSmsThrottle.class),
                null, null, null, mock(PhoneSmsTokenUtil.class));

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.resendPurchasedNumber("336039180", "STATUS_OK:forged"));

        assertEquals("当前状态不允许重新发送短信", error.getMessage());
        verify(heroSmsClient).getStatus("key", "336039180");
        verify(heroSmsClient, never()).reactivate(any(), any());
    }

    @Test
    void resendPurchasedNumberAllowsActiveListConfirmedSmsWhenGetStatusWaits() {
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        when(settingsService.getApiKey()).thenReturn("key");
        when(heroSmsClient.getStatus("key", "336039180"))
                .thenReturn(HeroSmsResponse.pending("STATUS_WAIT_CODE"));
        when(heroSmsClient.getActiveActivations("key", 0, 100)).thenReturn(Map.of(
                "items", List.of(Map.of(
                        "rentId", "336039180",
                        "status", "6",
                        "smsCode", "366637",
                        "smsText", "腾讯视频验证码 366637"
                )),
                "rawStatus", "success"
        ));
        when(heroSmsClient.reactivate("key", "336039180"))
                .thenReturn(HeroSmsResponse.number(
                        "{\"activationId\":\"reactivated-1\",\"phoneNumber\":\"447700900000\"}",
                        "reactivated-1",
                        "447700900000"));

        HeroSmsService service = newService(mock(HeroSmsLinkMapper.class), mock(HeroSmsAttemptMapper.class),
                mock(HeroSmsEventMapper.class), settingsService, heroSmsClient, mock(HeroSmsThrottle.class),
                null, null, null, mock(PhoneSmsTokenUtil.class));

        Map<String, Object> result = service.resendPurchasedNumber("336039180", "");

        assertEquals("{\"activationId\":\"reactivated-1\",\"phoneNumber\":\"447700900000\"}", result.get("raw"));
        verify(heroSmsClient).getStatus("key", "336039180");
        verify(heroSmsClient).getActiveActivations("key", 0, 100);
        verify(heroSmsClient).reactivate("key", "336039180");
    }

    @Test
    void importedReceivingAttemptDoesNotCloseProviderActivationAfterSms() {
        HeroSmsLinkMapper linkMapper = mock(HeroSmsLinkMapper.class);
        HeroSmsAttemptMapper attemptMapper = mock(HeroSmsAttemptMapper.class);
        HeroSmsEventMapper eventMapper = mock(HeroSmsEventMapper.class);
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        PhoneSmsTokenUtil tokenUtil = mock(PhoneSmsTokenUtil.class);

        HeroSmsLink link = new HeroSmsLink();
        link.setId(20L);
        link.setStatus("receiving");
        link.setCurrentAttemptId(30L);
        link.setExpiresAt(LocalDateTime.now().plusDays(1));

        HeroSmsAttempt attempt = new HeroSmsAttempt();
        attempt.setId(30L);
        attempt.setLinkId(20L);
        attempt.setStatus("receiving");
        attempt.setActivationId("336039180");
        attempt.setPhone("447378185624");
        attempt.setServiceCode("ot");
        attempt.setCountryId("16");
        attempt.setPollCount(0);
        attempt.setIpAddress("manual-import");
        attempt.setStartedAt(LocalDateTime.now());

        when(settingsService.getApiKey()).thenReturn("key");
        when(tokenUtil.hashToken("token")).thenReturn("hash");
        when(linkMapper.findByTokenHash("hash")).thenReturn(link);
        when(attemptMapper.findById(30L)).thenReturn(attempt);
        when(heroSmsClient.getStatus("key", "336039180"))
                .thenReturn(HeroSmsResponse.code("STATUS_OK:366637", "366637"));

        HeroSmsService service = newService(linkMapper, attemptMapper, eventMapper, settingsService,
                heroSmsClient, mock(HeroSmsThrottle.class), null, null, null, tokenUtil);

        service.getAttemptStatus("token", 30L);

        verify(attemptMapper).finishSuccess(30L, "366637", "STATUS_OK:366637", 1, null, 0);
        verify(linkMapper).markUsed(20L);
        verify(heroSmsClient, never()).setStatus("key", "336039180", 6);
    }

    @Test
    void importedReceivingAttemptUsesActiveActivationSmsWhenGetStatusNotFound() {
        HeroSmsLinkMapper linkMapper = mock(HeroSmsLinkMapper.class);
        HeroSmsAttemptMapper attemptMapper = mock(HeroSmsAttemptMapper.class);
        HeroSmsEventMapper eventMapper = mock(HeroSmsEventMapper.class);
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        PhoneSmsTokenUtil tokenUtil = mock(PhoneSmsTokenUtil.class);

        HeroSmsLink link = new HeroSmsLink();
        link.setId(20L);
        link.setStatus("receiving");
        link.setCurrentAttemptId(30L);
        link.setExpiresAt(LocalDateTime.now().plusDays(1));

        HeroSmsAttempt attempt = new HeroSmsAttempt();
        attempt.setId(30L);
        attempt.setLinkId(20L);
        attempt.setStatus("receiving");
        attempt.setActivationId("338938955");
        attempt.setPhone("447554621161");
        attempt.setServiceCode("ot");
        attempt.setCountryId("16");
        attempt.setPollCount(0);
        attempt.setIpAddress("manual-import");
        attempt.setStartedAt(LocalDateTime.now());

        when(settingsService.getApiKey()).thenReturn("key");
        when(tokenUtil.hashToken("token")).thenReturn("hash");
        when(linkMapper.findByTokenHash("hash")).thenReturn(link);
        when(attemptMapper.findById(30L)).thenReturn(attempt);
        when(heroSmsClient.getStatus("key", "338938955"))
                .thenReturn(HeroSmsResponse.error("{\"title\":\"NOT_FOUND\",\"details\":\"Activation Not Found\"}", "NOT_FOUND"));
        when(heroSmsClient.getActiveActivations("key", 0, 100)).thenReturn(Map.of(
                "items", List.of(Map.of(
                        "rentId", "338938955",
                        "phone", "447554621161",
                        "smsCode", "552711",
                        "smsText", "Your code is 552711"
                )),
                "rawStatus", "success"
        ));

        HeroSmsService service = newService(linkMapper, attemptMapper, eventMapper, settingsService,
                heroSmsClient, mock(HeroSmsThrottle.class), null, null, null, tokenUtil);

        service.getAttemptStatus("token", 30L);

        verify(attemptMapper).finishSuccess(30L, "552711", "Your code is 552711", 1, null, 0);
        verify(linkMapper).markUsed(20L);
        verify(heroSmsClient, never()).setStatus("key", "338938955", 8);
    }

    @Test
    void receivingRentAttemptStaysReceivingWhenGetStatusNotFoundButActivationStillActive() {
        HeroSmsLinkMapper linkMapper = mock(HeroSmsLinkMapper.class);
        HeroSmsAttemptMapper attemptMapper = mock(HeroSmsAttemptMapper.class);
        HeroSmsEventMapper eventMapper = mock(HeroSmsEventMapper.class);
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        PhoneSmsTokenUtil tokenUtil = mock(PhoneSmsTokenUtil.class);

        HeroSmsLink link = new HeroSmsLink();
        link.setId(20L);
        link.setStatus("receiving");
        link.setCurrentAttemptId(30L);
        link.setExpiresAt(LocalDateTime.now().plusDays(1));

        HeroSmsAttempt attempt = new HeroSmsAttempt();
        attempt.setId(30L);
        attempt.setLinkId(20L);
        attempt.setStatus("receiving");
        attempt.setProviderOrderType("rent");
        attempt.setProviderOrderId("336817048");
        attempt.setActivationId("336817048");
        attempt.setPhone("447346364996");
        attempt.setServiceCode("ot");
        attempt.setCountryId("16");
        attempt.setPollCount(0);
        attempt.setStartedAt(LocalDateTime.now());
        attempt.setRentExpiresAt(LocalDateTime.now().plusDays(7));

        when(tokenUtil.hashToken("token")).thenReturn("hash");
        when(linkMapper.findByTokenHash("hash")).thenReturn(link);
        when(attemptMapper.findById(30L)).thenReturn(attempt);
        when(settingsService.getApiKey()).thenReturn("key");
        when(heroSmsClient.getStatus("key", "336817048"))
                .thenReturn(HeroSmsResponse.error("{\"title\":\"NOT_FOUND\",\"details\":\"Activation Not Found\"}", "NOT_FOUND"));
        when(heroSmsClient.getActiveActivations("key", 0, 100)).thenReturn(Map.of(
                "items", List.of(Map.of(
                        "rentId", "336817048",
                        "phone", "447346364996",
                        "status", "4"
                )),
                "rawStatus", "success"
        ));
        when(linkMapper.findById(20L)).thenReturn(link);

        HeroSmsService service = newService(linkMapper, attemptMapper, eventMapper, settingsService,
                heroSmsClient, mock(HeroSmsThrottle.class), null, null, null, tokenUtil);

        service.getAttemptStatus("token", 30L);

        verify(attemptMapper).updatePollCount(30L, 1);
        verify(eventMapper).insert(eq(30L), eq("GET_ACTIVE_ACTIVATIONS_PENDING"), any(), eq(0L));
        verify(attemptMapper, never()).finishFailure(eq(30L), any(), any(), any(), anyInt(), any());
        verify(attemptMapper, never()).finishSuccess(eq(30L), any(), any(), anyInt(), any(), anyInt());
        verify(linkMapper, never()).markTerminal(20L, "error");
        verify(linkMapper, never()).markUsed(20L);
        verify(heroSmsClient, never()).getFullSms("key", "336817048");
        verify(heroSmsClient, never()).setStatus("key", "336817048", 8);
    }

    @SuppressWarnings("unchecked")
    @Test
    void listCountriesBuildsItemsFromSevenDayWebOffers() {
        HeroSmsSettingsService settingsService = mock(HeroSmsSettingsService.class);
        HeroSmsClient heroSmsClient = mock(HeroSmsClient.class);
        when(settingsService.getApiKey()).thenReturn("key");
        when(settingsService.getServiceCode()).thenReturn("ot");
        when(settingsService.getCountryId()).thenReturn("3");
        when(heroSmsClient.getCountries("key")).thenReturn(List.of(
                Map.of("id", 3, "rus", "Китай", "eng", "China", "chn", "中国", "visible", 1)
        ));
        when(heroSmsClient.getWebOffers("ot", "3")).thenReturn(webOffer("ot", 8, "0.25"));

        HeroSmsService service = new HeroSmsService(
                mock(HeroSmsLinkMapper.class),
                mock(HeroSmsAttemptMapper.class),
                mock(HeroSmsEventMapper.class),
                settingsService,
                heroSmsClient,
                mock(HeroSmsThrottle.class),
                null,
                null,
                null,
                mock(PhoneSmsTokenUtil.class),
                null,
                8,
                168,
                1200,
                3,
                120,
                10,
                1,
                1,
                10);

        Map<String, Object> result = service.listCountries("ot");
        List<Map<String, Object>> items = (List<Map<String, Object>>) result.get("items");

        assertEquals(1, items.size());
        assertEquals("3", items.get(0).get("id"));
        assertEquals("中国", items.get(0).get("name"));
        assertEquals("0.25", items.get(0).get("cost"));
        assertEquals(8, items.get(0).get("count"));
        verify(heroSmsClient).getWebOffers("ot", "3");
        verify(heroSmsClient, never()).getPrices(any(), any());
    }

    private Map<String, Object> webOffer(String serviceCode, int count, String price) {
        return Map.of("data", Map.of(serviceCode, Map.of("operators", List.of(
                Map.of("name", "any", "rentOffers", Map.of("0", Map.of("168", Map.of("count", count, "price", price))))
        ))));
    }

    private Map<String, Object> webOfferWithoutSevenDayRent(String serviceCode) {
        return Map.of("data", Map.of(serviceCode, Map.of("operators", List.of(
                Map.of(
                        "name", "any",
                        "localName", "very-long-provider-payload".repeat(40),
                        "rentOffers", Map.of("0", Map.of("144", Map.of("count", 1, "price", "0.24"))))
        ))));
    }

    private Map<String, Object> webOfferWithRentHours(String serviceCode, Integer... hours) {
        Map<String, Object> offers = new java.util.LinkedHashMap<>();
        for (Integer hour : hours) {
            offers.put(String.valueOf(hour), Map.of("count", 1, "price", "0.24"));
        }
        return Map.of("data", Map.of(serviceCode, Map.of("operators", List.of(
                Map.of("name", "any", "rentOffers", Map.of("0", offers))
        ))));
    }

    private HeroSmsService newService(HeroSmsLinkMapper linkMapper,
                                      HeroSmsAttemptMapper attemptMapper,
                                      HeroSmsEventMapper eventMapper,
                                      HeroSmsSettingsService settingsService,
                                      HeroSmsClient heroSmsClient,
                                      HeroSmsThrottle throttle,
                                      CardService cardService,
                                      CardMapper cardMapper,
                                      AdminMapper adminMapper,
                                      PhoneSmsTokenUtil tokenUtil) {
        return new HeroSmsService(
                linkMapper,
                attemptMapper,
                eventMapper,
                settingsService,
                heroSmsClient,
                throttle,
                cardService,
                cardMapper,
                adminMapper,
                tokenUtil,
                null,
                8,
                168,
                1200,
                3,
                120,
                10,
                1,
                1,
                10);
    }
}
