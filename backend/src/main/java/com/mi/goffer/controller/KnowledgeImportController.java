package com.mi.goffer.controller;

import com.mi.goffer.common.convention.exception.ClientException;
import com.mi.goffer.common.convention.result.Result;
import com.mi.goffer.common.convention.result.Results;
import com.mi.goffer.dto.resp.KnowledgeProgressRespDTO;
import com.mi.goffer.dto.resp.KnowledgeTaskRespDTO;
import com.mi.goffer.service.KnowledgeImportService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 管理端知识导入和版本切换接口
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/goffer/admin/knowledge")
public class KnowledgeImportController {

    private final KnowledgeImportService service;

    /**
     * 仅在管理员明确确认后投递任务。
     */
    @PostMapping("/documents/{id}/import")
    public Result<String> submit(@PathVariable long id) {
        return Results.success(service.submit(id));
    }

    /**
     * 查看历史任务与当前进度。
     */
    @GetMapping("/tasks")
    public Result<List<KnowledgeTaskRespDTO>> list() {
        return Results.success(service.list());
    }

    /**
     * 查看切片状态和错误信息。
     */
    @GetMapping("/tasks/{id}/chunks")
    public Result<List<KnowledgeProgressRespDTO>> progress(@PathVariable long id) {
        return Results.success(service.progress(id));
    }

    /**
     * 取消等待或执行中的任务。
     */
    @PostMapping("/tasks/{id}/cancel")
    public Result<Void> cancel(@PathVariable long id) {
        service.cancel(id);
        return Results.success();
    }

    /**
     * 重试未成功的切片。
     */
    @PostMapping("/tasks/{id}/retry")
    public Result<String> retry(@PathVariable long id) {
        return Results.success(service.retry(id));
    }

    /**
     * 启用或回滚至指定版本。
     */
    @PostMapping("/documents/{id}/activate")
    public Result<Void> activate(@PathVariable long id) {
        service.activate(id);
        return Results.success();
    }

    /**
     * 停用当前版本。
     */
    @PostMapping("/documents/{id}/deactivate")
    public Result<Void> deactivate(@PathVariable long id) {
        service.deactivate(id);
        return Results.success();
    }

    /**
     * 返回任务状态冲突及队列限制。
     */
    @ExceptionHandler(ClientException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public Result<Void> conflict(ClientException ex) {
        return Results.failure(ex);
    }
}
