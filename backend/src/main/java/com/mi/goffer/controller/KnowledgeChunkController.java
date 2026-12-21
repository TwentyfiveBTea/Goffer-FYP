package com.mi.goffer.controller;

import com.mi.goffer.common.convention.errorcode.BaseErrorCode;
import com.mi.goffer.common.convention.exception.ClientException;
import com.mi.goffer.common.convention.result.Result;
import com.mi.goffer.common.convention.result.Results;
import com.mi.goffer.common.enums.JobDirectionEnum;
import com.mi.goffer.dto.req.KnowledgeChunkReqDTO;
import com.mi.goffer.dto.resp.KnowledgeChunkPageRespDTO;
import com.mi.goffer.service.KnowledgeChunkService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import software.amazon.awssdk.core.exception.SdkException;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 管理端知识切片查询、单题录入与编辑接口
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/goffer/admin/knowledge/chunks")
public class KnowledgeChunkController {

    private final KnowledgeChunkService service;

    /**
     * 获取生效切片列表。
     */
    @GetMapping
    public Result<KnowledgeChunkPageRespDTO> list(@RequestParam(defaultValue = "") String keyword,
                                                 @RequestParam(required = false) JobDirectionEnum job,
                                                 @RequestParam(required = false) Long documentId,
                                                 @RequestParam(defaultValue = "1") int page,
                                                 @RequestParam(defaultValue = "10") int size) {
        return Results.success(service.list(keyword, job, documentId, page, size));
    }

    /**
     * 获取单条 Markdown 正文。
     */
    @GetMapping("/{id}")
    public Result<String> content(@PathVariable long id) {
        return Results.success(service.content(id));
    }

    /**
     * 录入单题并提交向量化。
     */
    @PostMapping
    public Result<String> create(@Valid @RequestBody KnowledgeChunkReqDTO request) {
        return Results.success(service.save(null, request));
    }

    /**
     * 基于原切片所在的生效版本创建修订。
     */
    @PutMapping("/{id}")
    public Result<String> edit(@PathVariable long id, @Valid @RequestBody KnowledgeChunkReqDTO request) {
        return Results.success(service.save(id, request));
    }

    @ExceptionHandler(ClientException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Result<Void> invalid(ClientException ex) {
        return Results.failure(ex);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Result<Void> invalidRequest() {
        return Results.failure(BaseErrorCode.CLIENT_ERROR.code(), "请检查岗位、分类、标题和正文");
    }

    @ExceptionHandler(SdkException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public Result<Void> unavailable() {
        return Results.failure(BaseErrorCode.SERVICE_ERROR.code(), "请检查知识库 MinIO 服务和应用配置");
    }
}
