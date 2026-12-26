package com.mi.goffer.service.impl;

import com.mi.goffer.dao.entity.MessagesDO;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/26
 * @Description: 核对不同会话的摘要触发角色与阈值
 */
class ConversationContextManagerTest {
    private final ConversationContextManager manager = new ConversationContextManager(null, null, null);

    @Test
    void countOnlyCandidateTurnsInInterviews() {
        var candidate = MessagesDO.builder().role("candidate").build();
        assertFalse(manager.needCompress(Collections.nCopies(11, candidate), 2));
        assertTrue(manager.needCompress(Collections.nCopies(12, candidate), 1));
        assertTrue(manager.needCompress(Collections.nCopies(12, candidate), 2));
        assertFalse(manager.needCompress(Collections.nCopies(12, candidate), 0));
    }

    @Test
    void countOnlyUserTurnsInGeneralChat() {
        var user = MessagesDO.builder().role("user").build();
        assertTrue(manager.needCompress(Collections.nCopies(8, user), 0));
        assertFalse(manager.needCompress(Collections.nCopies(12, user), 1));
    }
}
