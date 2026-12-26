package com.mi.goffer.common.interceptor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mi.goffer.common.context.UserContext;
import com.mi.goffer.common.convention.errorcode.BaseErrorCode;
import com.mi.goffer.common.convention.exception.ClientException;
import com.mi.goffer.common.convention.result.Results;
import com.mi.goffer.common.util.JwtUtil;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.cors.CorsUtils;
import org.springframework.web.servlet.AsyncHandlerInterceptor;

import java.io.IOException;

/**
 * @Author: TwentyFiveBTea
 * @Date: 2026/3/20 20:35
 * @Description: 认证拦截器
 */

@Component
@RequiredArgsConstructor
public class AuthInterceptor implements AsyncHandlerInterceptor {

    private final JwtUtil jwtUtil;
    private final ObjectMapper mapper;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        if (request.getDispatcherType() == DispatcherType.ERROR || CorsUtils.isPreFlightRequest(request)) {
            return true;
        }
        String header = request.getHeader("Authorization");
        if (header == null || header.isBlank()) {
            return reject(response, BaseErrorCode.USER_NOT_LOGIN);
        }
        try {
            String token = jwtUtil.extractTokenFromHeader(header);
            String userId = jwtUtil.parseUserId(token);
            if (userId != null && !userId.isBlank() && jwtUtil.isCurrentToken(userId, token)) {
                UserContext.setCurrentUserId(userId);
                return true;
            }
        } catch (ClientException ex) {
            return reject(response, BaseErrorCode.TOKEN_INVALID);
        }
        return reject(response, BaseErrorCode.TOKEN_INVALID);
    }

    private boolean reject(HttpServletResponse response, BaseErrorCode error) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json;charset=UTF-8");
        mapper.writeValue(response.getOutputStream(), Results.failure(error.code(), error.message()));
        return false;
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
