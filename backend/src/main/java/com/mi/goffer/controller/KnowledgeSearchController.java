package com.mi.goffer.controller;

import com.mi.goffer.common.convention.errorcode.BaseErrorCode;
import com.mi.goffer.common.convention.exception.BaseException;
import com.mi.goffer.common.convention.result.Result;
import com.mi.goffer.common.convention.result.Results;
import com.mi.goffer.dto.req.KnowledgeSearchReqDTO;
import com.mi.goffer.dto.resp.KnowledgeSearchRespDTO;
import com.mi.goffer.service.KnowledgeSearchService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 管理端知识检索测试接口
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/goffer/admin/knowledge/search")
public class KnowledgeSearchController {

    private final KnowledgeSearchService service;

    @PostMapping
    public Result<KnowledgeSearchRespDTO> search(@Valid @RequestBody KnowledgeSearchReqDTO request) {
        return Results.success(service.search(request));
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Result<Void> invalid() {
        return Results.failure(BaseErrorCode.CLIENT_ERROR.code(), "请检查问题、岗位、分类、Top K（1–20）及相似度阈值（-1 至 1）");
    }

    @ExceptionHandler(BaseException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public Result<Void> unavailable(BaseException ex) {
        return Results.failure(BaseErrorCode.SERVICE_ERROR.code(), ex.getMessage());
    }
}
