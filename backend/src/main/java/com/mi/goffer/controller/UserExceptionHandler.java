package com.mi.goffer.controller;

import com.mi.goffer.common.convention.errorcode.BaseErrorCode;
import com.mi.goffer.common.convention.exception.ClientException;
import com.mi.goffer.common.convention.result.Result;
import com.mi.goffer.common.convention.result.Results;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/26
 * @Description: 用户与面试接口业务错误响应
 */
@RestControllerAdvice(assignableTypes = {UserController.class, ChatController.class, ScoreController.class})
public class UserExceptionHandler {

    @ExceptionHandler(ClientException.class)
    public ResponseEntity<Result<Void>> handle(ClientException ex) {
        int status = 400;
        if (BaseErrorCode.SESSION_NOT_FOUND.code().equals(ex.getErrorCode())) {
            status = 403;
        } else if (BaseErrorCode.EMAIL_CODE_TOO_FREQUENT.code().equals(ex.getErrorCode())) {
            status = 429;
        }
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).body(Results.failure(ex));
    }
}
