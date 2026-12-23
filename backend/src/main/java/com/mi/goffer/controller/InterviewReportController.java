package com.mi.goffer.controller;

import com.mi.goffer.common.context.UserContext;
import com.mi.goffer.common.convention.exception.ClientException;
import com.mi.goffer.common.convention.result.Result;
import com.mi.goffer.common.convention.result.Results;
import com.mi.goffer.dto.req.ReflectionDTO;
import com.mi.goffer.service.InterviewReportService;
import com.mi.goffer.vo.InterviewReportVO;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/23
 * @Description: 面试报告查看、导出数据及自述回顾授权
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/goffer/interview/report/{id}")
public class InterviewReportController {
    private final InterviewReportService reports;

    @GetMapping
    public Result<InterviewReportVO> get(@PathVariable Long id, HttpServletResponse response) {
        response.setHeader("Cache-Control", "private, no-store");
        return Results.success(reports.get(UserContext.getCurrentUserId(), id));
    }

    @PostMapping("/reflection")
    public Result<Void> reflect(@PathVariable Long id, @Valid @RequestBody ReflectionDTO request) {
        reports.reflect(UserContext.getCurrentUserId(), id, request);
        return Results.success();
    }

    @DeleteMapping
    public Result<Void> delete(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean permanent) {
        reports.delete(UserContext.getCurrentUserId(), id, permanent);
        return Results.success();
    }

    @ExceptionHandler(ClientException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public Result<Void> denied(ClientException ex) {
        return Results.failure(ex);
    }
}
