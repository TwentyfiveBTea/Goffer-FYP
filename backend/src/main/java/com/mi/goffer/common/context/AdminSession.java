package com.mi.goffer.common.context;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 仅在当前请求内传递已验证的管理员身份和会话编号
 */
public record AdminSession(String username, String sessionId, long expiresAt) {

    public static final String ATTRIBUTE = "goffer.adminSession";
}
