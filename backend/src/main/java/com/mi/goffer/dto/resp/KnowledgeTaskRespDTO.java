package com.mi.goffer.dto.resp;

import com.mi.goffer.common.enums.KnowledgeTaskStatusEnum;

import java.util.Date;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 导入任务的版本、进度和可用操作
 */
public record KnowledgeTaskRespDTO(String id, String documentId, String name, int version,
                                   KnowledgeTaskStatusEnum status, int total, int success, int failed,
                                   String error, Date createdAt, Date startedAt, Date finishedAt,
                                   boolean latest, boolean retryable) {
}
