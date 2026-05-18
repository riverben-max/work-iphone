package org.xxg.backend.backend.service.herosms;

import org.junit.jupiter.api.Test;
import org.xxg.backend.backend.entity.HeroSmsLink;
import org.xxg.backend.backend.mapper.HeroSmsAttemptMapper;
import org.xxg.backend.backend.mapper.HeroSmsEventMapper;
import org.xxg.backend.backend.mapper.HeroSmsLinkMapper;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HeroSmsAdminServiceTest {
    @Test
    void listLinksClampsPaginationAndReturnsCount() {
        HeroSmsLinkMapper linkMapper = mock(HeroSmsLinkMapper.class);
        HeroSmsAdminService service = new HeroSmsAdminService(linkMapper, mock(HeroSmsAttemptMapper.class), mock(HeroSmsEventMapper.class));

        when(linkMapper.findAdminList(200, 0)).thenReturn(List.of(Map.of("id", 1L)));
        when(linkMapper.countAll()).thenReturn(1);

        Map<String, Object> result = service.listLinks(999, -10);

        assertEquals(1, result.get("total"));
        assertEquals(200, result.get("limit"));
        assertEquals(0, result.get("offset"));
        verify(linkMapper).findAdminList(200, 0);
    }

    @Test
    void deleteLinkRejectsNonTerminalLinks() {
        HeroSmsLinkMapper linkMapper = mock(HeroSmsLinkMapper.class);
        HeroSmsAdminService service = new HeroSmsAdminService(linkMapper, mock(HeroSmsAttemptMapper.class), mock(HeroSmsEventMapper.class));
        HeroSmsLink pending = new HeroSmsLink();
        pending.setId(20L);
        pending.setStatus(HeroSmsStatuses.PENDING);

        when(linkMapper.findById(20L)).thenReturn(pending);

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.deleteLink(20L));

        assertEquals("当前 HeroSMS 链接状态不允许删除", error.getMessage());
    }
}
