package com.mi.goffer.controller;

import com.mi.goffer.common.convention.errorcode.BaseErrorCode;
import com.mi.goffer.common.convention.exception.ClientException;
import com.mi.goffer.common.convention.result.Result;
import com.mi.goffer.common.convention.result.Results;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/26
 * @Description: 用户与面试接口业务错误响应
 */
@RestControllerAdvice(assignableTypes = {UserController.class, ChatController.class, ScoreController.class})
public class UserExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Result<Void>> invalid(MethodArgumentNotValidException ex) {
        var error = ex.getBindingResult().getFieldError();
        return handle(new ClientException(error == null ? "请求参数有误" : error.getDefaultMessage()));
    }

    @ExceptionHandler(ClientException.class)
    public ResponseEntity<Result<Void>> handle(ClientException ex) {
        int status = 400;
        if (BaseErrorCode.SESSION_NOT_FOUND.code().equals(ex.getErrorCode())) {
            status = 403;
        } else if (BaseErrorCode.EMAIL_CODE_TOO_FREQUENT.code().equals(ex.getErrorCode())) {
            status = 429;
        } else if (BaseErrorCode.SESSION_BUSY.code().equals(ex.getErrorCode())
                || BaseErrorCode.INTERVIEW_FINISHED.code().equals(ex.getErrorCode())) {
            status = 409;
        } else if (BaseErrorCode.MODEL_TIMEOUT.code().equals(ex.getErrorCode())) {
            status = 504;
        } else if (BaseErrorCode.MODEL_RESPONSE_FAILED.code().equals(ex.getErrorCode())) {
            status = 502;
        }
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).body(Results.failure(ex));
    }
}
