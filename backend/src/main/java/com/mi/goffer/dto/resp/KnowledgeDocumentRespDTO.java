package com.mi.goffer.dto.resp;

import com.mi.goffer.common.enums.JobDirectionEnum;
import com.mi.goffer.common.enums.KnowledgeDocumentStatusEnum;

import java.util.Date;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 知识文档版本摘要，长整型标识按字符串返回
 */
public record KnowledgeDocumentRespDTO(String id, String name, int version, String category,
                                       JobDirectionEnum jobDirection, int chunkCount, long size,
                                       KnowledgeDocumentStatusEnum status, Date createdAt, boolean active) {
}
