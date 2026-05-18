package org.xxg.backend.backend.service.herosms;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.xxg.backend.backend.entity.Admin;
import org.xxg.backend.backend.entity.Card;
import org.xxg.backend.backend.mapper.AdminMapper;
import org.xxg.backend.backend.mapper.CardMapper;
import org.xxg.backend.backend.mapper.HeroSmsLinkMapper;
import org.xxg.backend.backend.service.CardService;
import org.xxg.backend.backend.util.PhoneSmsTokenUtil;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HeroSmsLinkFactoryTest {
    @Test
    void createCardBackedLinkUsesExistingCardAndTokenFramework() {
        HeroSmsLinkMapper linkMapper = mock(HeroSmsLinkMapper.class);
        CardService cardService = mock(CardService.class);
        CardMapper cardMapper = mock(CardMapper.class);
        AdminMapper adminMapper = mock(AdminMapper.class);
        PhoneSmsTokenUtil tokenUtil = mock(PhoneSmsTokenUtil.class);
        HeroSmsLinkFactory factory = new HeroSmsLinkFactory(linkMapper, cardService, cardMapper, adminMapper, tokenUtil, 8);

        Admin admin = new Admin();
        admin.setId(1L);
        admin.setUsername("admin");
        Card generated = new Card();
        generated.setCardKey("CARD-1");
        Card persisted = new Card();
        persisted.setId(9L);
        persisted.setCardKey("CARD-1");

        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("admin", "n/a"));
        when(adminMapper.findByUsername("admin")).thenReturn(admin);
        when(cardService.createCards(1, "time", 30, 0, "web", "sha1", 0,
                "admin", 1L, "admin", null)).thenReturn(List.of(generated));
        when(cardMapper.findByCardKey("CARD-1")).thenReturn(persisted);
        when(tokenUtil.generateToken()).thenReturn("token-12345678");
        when(tokenUtil.hashToken("token-12345678")).thenReturn("hash");
        when(linkMapper.insert(eq(9L), eq("hash"), eq("12345678"), any(LocalDateTime.class), eq(30))).thenReturn(20L);

        try {
            Map<String, Object> result = factory.createCardBackedLink(30);

            assertEquals(20L, result.get("linkId"));
            assertEquals(9L, result.get("cardId"));
            assertEquals("CARD-1", result.get("cardKey"));
            assertEquals(30, result.get("membershipDays"));
            assertEquals("token-12345678", result.get("smsToken"));
            assertEquals("/hero-sms/token-12345678", result.get("smsPath"));
            assertEquals("hero_sms", result.get("provider"));
            verify(linkMapper).insert(eq(9L), eq("hash"), eq("12345678"), any(LocalDateTime.class), eq(30));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
