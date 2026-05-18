package org.xxg.backend.backend.service.herosms;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.xxg.backend.backend.entity.HeroSmsLink;
import org.xxg.backend.backend.mapper.HeroSmsAttemptMapper;
import org.xxg.backend.backend.mapper.HeroSmsEventMapper;
import org.xxg.backend.backend.mapper.HeroSmsLinkMapper;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
public class HeroSmsAdminService {
    private final HeroSmsLinkMapper linkMapper;
    private final HeroSmsAttemptMapper attemptMapper;
    private final HeroSmsEventMapper eventMapper;

    public HeroSmsAdminService(HeroSmsLinkMapper linkMapper,
                               HeroSmsAttemptMapper attemptMapper,
                               HeroSmsEventMapper eventMapper) {
        this.linkMapper = linkMapper;
        this.attemptMapper = attemptMapper;
        this.eventMapper = eventMapper;
    }

    public Map<String, Object> listLinks(int limit, int offset) {
        int safeLimit = Math.min(Math.max(limit, 1), 200);
        int safeOffset = Math.max(offset, 0);
        Map<String, Object> result = new HashMap<>();
        result.put("items", linkMapper.findAdminList(safeLimit, safeOffset));
        result.put("total", linkMapper.countAll());
        result.put("limit", safeLimit);
        result.put("offset", safeOffset);
        return result;
    }

    public List<Map<String, Object>> listAttempts(int limit) {
        return attemptMapper.findRecent(limit <= 0 ? 50 : Math.min(limit, 200));
    }

    public List<Map<String, Object>> listAttemptEvents(Long attemptId) {
        if (attemptId == null) {
            throw new RuntimeException("HeroSMS 接码任务 ID 不能为空");
        }
        return eventMapper.findByAttempt(attemptId);
    }

    public Map<String, Object> stats() {
        Map<String, Object> result = new HashMap<>();
        result.putAll(linkMapper.stats());
        result.putAll(attemptMapper.stats());
        return result;
    }

    public void revokeLink(Long linkId) {
        HeroSmsLink link = linkMapper.findById(linkId);
        if (link == null) {
            throw new RuntimeException("HeroSMS 链接不存在");
        }
        if (linkMapper.revoke(linkId) != 1) {
            throw new RuntimeException("当前 HeroSMS 链接状态不允许撤销");
        }
    }

    @Transactional
    public int deleteLink(Long linkId) {
        HeroSmsLink link = linkMapper.findById(linkId);
        if (link == null) {
            throw new RuntimeException("HeroSMS 链接不存在");
        }
        if (!isDeletableLink(link)) {
            throw new RuntimeException("当前 HeroSMS 链接状态不允许删除");
        }
        return linkMapper.deleteCascade(linkId);
    }

    private boolean isDeletableLink(HeroSmsLink link) {
        if (link == null || link.getStatus() == null) {
            return false;
        }
        String status = link.getStatus();
        if (HeroSmsStatuses.PENDING.equals(status) || HeroSmsStatuses.RECEIVING.equals(status) || HeroSmsStatuses.QUEUED.equals(status)) {
            return false;
        }
        return HeroSmsStatuses.ERROR.equals(status) || HeroSmsStatuses.TIMEOUT.equals(status) || HeroSmsStatuses.EXPIRED.equals(status)
                || HeroSmsStatuses.REVOKED.equals(status) || HeroSmsStatuses.USED.equals(status);
    }
}
