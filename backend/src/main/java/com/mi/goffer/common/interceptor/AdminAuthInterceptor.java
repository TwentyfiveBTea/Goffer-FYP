package com.mi.goffer.common.interceptor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mi.goffer.common.context.AdminSession;
import com.mi.goffer.common.convention.errorcode.BaseErrorCode;
import com.mi.goffer.common.convention.result.Results;
import com.mi.goffer.service.AdminAuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.cors.CorsUtils;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.util.Optional;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 管理接口强制认证
 */
@Component
@RequiredArgsConstructor
public class AdminAuthInterceptor implements HandlerInterceptor {

    private final AdminAuthService adminAuthService;
    private final ObjectMapper objectMapper;

    /**
     * 预检不携带身份，实际业务请求必须通过管理员认证。
     */
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        if (CorsUtils.isPreFlightRequest(request)) {
            return true;
        }
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        Optional<AdminSession> session = Optional.empty();
        if (header != null && header.startsWith("Bearer ")) {
            session = adminAuthService.authenticate(header.substring(7));
        }
        if (session.isEmpty()) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            objectMapper.writeValue(response.getOutputStream(),
                    Results.failure(BaseErrorCode.TOKEN_INVALID.code(), "管理员登录已失效，请重新登录"));
            return false;
        }
        request.setAttribute(AdminSession.ATTRIBUTE, session.get());
        return true;
    }
}
