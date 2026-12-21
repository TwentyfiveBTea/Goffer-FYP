package com.mi.goffer.service;

import com.mi.goffer.dto.resp.KnowledgeProgressRespDTO;
import com.mi.goffer.dto.resp.KnowledgeTaskRespDTO;

import java.util.List;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 知识文档导入、重试、取消和版本管理
 */
public interface KnowledgeImportService {

    /**
     * 确认导入草稿，返回任务编号。
     */
    String submit(long documentId);

    /**
     * 保留成功切片并创建新一轮重试任务。
     */
    String retry(long taskId);

    /**
     * 停止指定任务，保留已完成的向量。
     */
    void cancel(long taskId);

    /**
     * 查询导入任务与进度。
     */
    List<KnowledgeTaskRespDTO> list();

    /**
     * 按原始顺序查看最新任务的切片结果。
     */
    List<KnowledgeProgressRespDTO> progress(long taskId);

    /**
     * 将已完成的文档切换为当前生效版本。
     */
    void activate(long documentId);

    /**
     * 停止检索指定的生效版本。
     */
    void deactivate(long documentId);
}
