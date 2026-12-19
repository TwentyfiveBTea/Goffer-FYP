package com.mi.goffer.service;

import com.mi.goffer.common.context.AdminSession;
import com.mi.goffer.dto.req.AdminLoginReqDTO;
import com.mi.goffer.dto.resp.AdminLoginRespDTO;

import java.util.Optional;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 管理员会话服务
 */
public interface AdminAuthService {

    /**
     * 验证管理员凭证并创建独立会话
     */
    AdminLoginRespDTO login(AdminLoginReqDTO reqDTO);

    /**
     * 校验签名、身份和会话状态
     */
    Optional<AdminSession> authenticate(String token);

    /**
     * 仅注销指定会话
     */
    void logout(AdminSession session);
}
