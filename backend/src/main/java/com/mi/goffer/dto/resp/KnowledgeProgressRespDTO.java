package com.mi.goffer.dto.resp;

import com.mi.goffer.common.enums.EmbeddingStatusEnum;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 切片级导入进度与失败原因
 */
public record KnowledgeProgressRespDTO(int index, String title, EmbeddingStatusEnum status, String error) {
}
