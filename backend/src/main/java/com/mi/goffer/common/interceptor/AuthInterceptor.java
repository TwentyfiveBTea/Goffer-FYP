package com.mi.goffer.common.interceptor;

import com.mi.goffer.common.context.UserContext;
import com.mi.goffer.common.convention.exception.ClientException;
import com.mi.goffer.common.util.JwtUtil;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.AsyncHandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

/**
 * @Author: TwentyFiveBTea
 * @Date: 2026/3/20 20:35
 * @Description: 认证拦截器
 */

@Slf4j
@Component
@RequiredArgsConstructor
public class AuthInterceptor implements AsyncHandlerInterceptor {

    private final JwtUtil jwtUtil;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // 容器转发到 /error 时保留原始状态，避免将管理员令牌再次当作用户令牌解析。
        if (request.getDispatcherType() == DispatcherType.ERROR) {
            return true;
        }
        // 从请求头提取 Token
        String authHeader = request.getHeader("Authorization");

        String pattern = String.valueOf(request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE));
        boolean hardware = pattern.startsWith("/goffer/hardware/");
        // 硬件数据只能由已登录用户访问。其他路径沿用原放行规则。
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            if (hardware && !"OPTIONS".equals(request.getMethod())) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                return false;
            }
            return true;
        }

        String token = jwtUtil.extractTokenFromHeader(authHeader);
        // 解析用户信息并存入上下文
        String userId;
        try {
            userId = jwtUtil.parseUserId(token);
        } catch (Exception e) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return false;
        }

        // 检查用户ID是否有效
        if (userId == null || userId.isEmpty()) {
            log.warn("解析得到的用户ID为空");
            throw new ClientException("用户未授权");
        }

        if (hardware && !jwtUtil.isCurrentToken(userId, token)) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return false;
        }
        // 检查用户 Token 是否存在于 Redis（已退出登录则不在）
        if (!hardware && !jwtUtil.isTokenExists(userId)) {
            log.warn("Redis中不存在该用户的token: {}", userId);
            throw new ClientException("Token已失效，请重新登录");
        }

        UserContext.setCurrentUserId(userId);
        return true;
    }


    @Override
    public void afterConcurrentHandlingStarted(HttpServletRequest request, HttpServletResponse response, Object handler) {
        UserContext.clear();
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        UserContext.clear();
    }
}
