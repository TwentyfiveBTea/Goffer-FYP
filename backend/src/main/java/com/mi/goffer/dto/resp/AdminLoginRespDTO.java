package com.mi.goffer.dto.resp;

import lombok.Builder;
import lombok.Getter;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 管理员登录结果
 */
@Getter
@Builder
public class AdminLoginRespDTO {

    /**
     * 管理员账号
     */
    private final String username;

    /**
     * 当前会话令牌
     */
    private final String token;
}
