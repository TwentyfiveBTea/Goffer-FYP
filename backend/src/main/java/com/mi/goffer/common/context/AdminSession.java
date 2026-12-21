package com.mi.goffer.common.context;

import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 仅在当前请求内传递已验证的管理员身份和会话编号
 */
@Getter
@AllArgsConstructor
@EqualsAndHashCode
public class AdminSession {

    /**
     * 请求中的管理员会话属性名
     */
    public static final String ATTRIBUTE = "goffer.adminSession";

    /**
     * 管理员账号
     */
    private final String username;

    /**
     * 会话编号
     */
    private final String sessionId;

    /**
     * 会话过期时间戳（毫秒）
     */
    private final long expiresAt;
}
