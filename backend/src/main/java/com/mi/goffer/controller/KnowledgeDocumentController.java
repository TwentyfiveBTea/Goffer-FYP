package com.mi.goffer.controller;

import com.mi.goffer.common.convention.errorcode.BaseErrorCode;
import com.mi.goffer.common.convention.exception.ClientException;
import com.mi.goffer.common.convention.result.Result;
import com.mi.goffer.common.convention.result.Results;
import com.mi.goffer.dto.req.KnowledgeDraftReqDTO;
import com.mi.goffer.dto.resp.KnowledgeDocumentRespDTO;
import com.mi.goffer.dto.resp.KnowledgeDraftRespDTO;
import com.mi.goffer.dto.resp.KnowledgePreviewRespDTO;
import com.mi.goffer.service.KnowledgeDocumentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.exception.SdkException;

import java.util.List;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 管理端知识文档与草稿接口
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/goffer/admin/knowledge/documents")
public class KnowledgeDocumentController {

    private final KnowledgeDocumentService service;

    /**
     * 预览所选 Markdown 文档。
     */
    @PostMapping("/preview")
    public Result<List<KnowledgePreviewRespDTO>> preview(@RequestParam("files") List<MultipartFile> files) {
        return Results.success(service.preview(files));
    }

    /**
     * 保存不可变原文与未向量化的切片。
     */
    @PostMapping("/drafts")
    public Result<KnowledgeDraftRespDTO> save(@RequestPart("file") MultipartFile file,
                                              @Valid @RequestPart("options") KnowledgeDraftReqDTO options) {
        return Results.success(service.save(file, options));
    }

    /**
     * 查询文档版本列表。
     */
    @GetMapping
    public Result<List<KnowledgeDocumentRespDTO>> list(@RequestParam(defaultValue = "false") boolean deleted) {
        return Results.success(service.list(deleted));
    }

    /**
     * 将指定版本移入回收站。
     */
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable long id) {
        service.setDeleted(id, true);
        return Results.success();
    }

    /**
     * 恢复指定版本，不自动切换生效版本。
     */
    @PostMapping("/{id}/restore")
    public Result<Void> restore(@PathVariable long id) {
        service.setDeleted(id, false);
        return Results.success();
    }

    /**
     * 回显指定版本。
     */
    @GetMapping("/{id}")
    public Result<KnowledgePreviewRespDTO> detail(@PathVariable long id) {
        return Results.success(service.detail(id));
    }

    /**
     * 不向前端返回请求正文或内部存储信息。
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Result<Void> invalidOptions() {
        return Results.failure(BaseErrorCode.CLIENT_ERROR.code(), "请检查一级分类、岗位和切片内容");
    }

    /**
     * 存储不可用时保留当前页面的编辑内容。
     */
    @ExceptionHandler(SdkException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public Result<Void> storageUnavailable() {
        return Results.failure(BaseErrorCode.SERVICE_ERROR.code(), "原文存储不可用，请检查知识库 MinIO 服务和应用配置");
    }

    /**
     * 返回可供管理员修正的业务错误。
     */
    @ExceptionHandler(ClientException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Result<Void> invalid(ClientException ex) {
        return Results.failure(ex);
    }
}
