package org.xxg.backend.backend.service.herosms;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.xxg.backend.backend.entity.Admin;
import org.xxg.backend.backend.entity.Card;
import org.xxg.backend.backend.mapper.AdminMapper;
import org.xxg.backend.backend.mapper.CardMapper;
import org.xxg.backend.backend.mapper.HeroSmsLinkMapper;
import org.xxg.backend.backend.service.CardService;
import org.xxg.backend.backend.util.PhoneSmsTokenUtil;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
public class HeroSmsLinkFactory {
    private final HeroSmsLinkMapper linkMapper;
    private final CardService cardService;
    private final CardMapper cardMapper;
    private final AdminMapper adminMapper;
    private final PhoneSmsTokenUtil tokenUtil;
    private final int linkExpireDays;

    public HeroSmsLinkFactory(HeroSmsLinkMapper linkMapper,
                              CardService cardService,
                              CardMapper cardMapper,
                              AdminMapper adminMapper,
                              PhoneSmsTokenUtil tokenUtil,
                              @Value("${hero-sms.link-expire-days:8}") int linkExpireDays) {
        this.linkMapper = linkMapper;
        this.cardService = cardService;
        this.cardMapper = cardMapper;
        this.adminMapper = adminMapper;
        this.tokenUtil = tokenUtil;
        this.linkExpireDays = Math.max(1, linkExpireDays);
    }

    public Map<String, Object> createCardBackedLink(int membershipDays) {
        Admin currentAdmin = resolveCurrentAdmin();
        int days = Math.max(0, membershipDays);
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
        Long linkId = linkMapper.insert(persisted.getId(), tokenHash, suffix, LocalDateTime.now().plusDays(linkExpireDays), days);

        Map<String, Object> result = new HashMap<>();
        result.put("linkId", linkId);
        result.put("cardId", persisted.getId());
        result.put("cardKey", cardKey);
        result.put("membershipDays", days);
        result.put("smsToken", token);
        result.put("smsPath", "/hero-sms/" + token);
        result.put("provider", "hero_sms");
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
}
