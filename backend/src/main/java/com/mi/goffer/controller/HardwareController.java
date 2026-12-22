package com.mi.goffer.controller;

import com.mi.goffer.common.context.UserContext;
import com.mi.goffer.common.convention.errorcode.BaseErrorCode;
import com.mi.goffer.common.convention.exception.ClientException;
import com.mi.goffer.common.convention.result.Result;
import com.mi.goffer.common.convention.result.Results;
import com.mi.goffer.dto.req.HardwareControlReqDTO;
import com.mi.goffer.dto.resp.HardwareDeviceRespDTO;
import com.mi.goffer.dto.resp.HardwareFrameRespDTO;
import com.mi.goffer.service.HardwareService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

import java.util.List;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/22
 * @Description: 独立监测与面试监测设备列表、连接控制及实时数据接口
 */
@RestController
@RequestMapping("/goffer/hardware")
@RequiredArgsConstructor
public class HardwareController {

    private final HardwareService hardware;

    @GetMapping("/devices")
    public Result<List<HardwareDeviceRespDTO>> list(@RequestParam(required = false) Long sessionId) {
        return Results.success(hardware.list(UserContext.getCurrentUserId(), sessionId));
    }

    @PostMapping("/devices/{id}/{action:connect|takeover|renew|release}")
    public Result<String> control(@PathVariable String id, @PathVariable String action,
                                  @RequestHeader("Authorization") String authorization,
                                  @Valid @RequestBody HardwareControlReqDTO request) {
        return Results.success(hardware.control(UserContext.getCurrentUserId(), authorization.substring(7), id, action, request));
    }

    @GetMapping(value = "/stream/{collectionId}", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<Flux<HardwareFrameRespDTO>> stream(
            @PathVariable String collectionId, @RequestParam(required = false) Long sessionId,
            @RequestHeader("Authorization") String authorization) {
        try {
            Flux<HardwareFrameRespDTO> frames = hardware.stream(UserContext.getCurrentUserId(),
                    authorization.substring(7), collectionId, sessionId);
            return ResponseEntity.ok().body(frames);
        } catch (ClientException ex) {
            // SSE 请求仅接受事件流，拒绝时不写入普通 JSON 响应。
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
    }

    @ExceptionHandler(ClientException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public Result<Void> conflict(ClientException ex) {
        return Results.failure(ex);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Result<Void> invalid() {
        return Results.failure(BaseErrorCode.CLIENT_ERROR.code(), "请提供有效的控制凭证");
    }
}
