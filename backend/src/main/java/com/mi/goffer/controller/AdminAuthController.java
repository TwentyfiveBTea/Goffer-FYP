package com.mi.goffer.controller;

import com.mi.goffer.common.context.AdminSession;
import com.mi.goffer.common.convention.errorcode.BaseErrorCode;
import com.mi.goffer.common.convention.exception.ClientException;
import com.mi.goffer.common.convention.result.Result;
import com.mi.goffer.common.convention.result.Results;
import com.mi.goffer.dto.req.AdminLoginReqDTO;
import com.mi.goffer.dto.resp.AdminLoginRespDTO;
import com.mi.goffer.service.AdminAuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 知识库管理员登录与会话接口
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/goffer/admin")
public class AdminAuthController {

    private final AdminAuthService adminAuthService;

    /**
     * 登录并禁止客户端缓存令牌响应。
     */
    @PostMapping("/login")
    public ResponseEntity<Result<AdminLoginRespDTO>> login(@Valid @RequestBody AdminLoginReqDTO reqDTO) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(Results.success(adminAuthService.login(reqDTO)));
    }

    /**
     * 返回本次请求已验证的账号。
     */
    @GetMapping("/info")
    public Result<Map<String, Object>> info(@RequestAttribute(AdminSession.ATTRIBUTE) AdminSession session) {
        return Results.success(Map.of("username", session.getUsername(), "expiresAt", session.getExpiresAt()));
    }

    /**
     * 注销当前管理会话。
     */
    @PostMapping("/logout")
    public Result<Void> logout(@RequestAttribute(AdminSession.ATTRIBUTE) AdminSession session) {
        adminAuthService.logout(session);
        return Results.success();
    }

    /**
     * 不输出校验异常中的密码原值。
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Result<Void> handleInvalidCredentials() {
        return Results.failure(BaseErrorCode.CLIENT_ERROR.code(), "管理员账号或密码格式不正确");
    }

    /**
     * 区分凭证错误与登录受限。
     */
    @ExceptionHandler(ClientException.class)
    public ResponseEntity<Result<Void>> handleLoginFailure(ClientException ex) {
        HttpStatus status = BaseErrorCode.ADMIN_LOGIN_LOCKED.code().equals(ex.getErrorCode())
                ? HttpStatus.TOO_MANY_REQUESTS : HttpStatus.UNAUTHORIZED;
        return ResponseEntity.status(status).body(Results.failure(ex));
    }
}
