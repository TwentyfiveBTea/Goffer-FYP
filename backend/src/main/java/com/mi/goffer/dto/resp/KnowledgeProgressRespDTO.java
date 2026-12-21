package com.mi.goffer.dto.resp;

import com.mi.goffer.common.enums.EmbeddingStatusEnum;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 切片级导入进度与失败原因
 */
@Getter
@AllArgsConstructor
@EqualsAndHashCode
public class KnowledgeProgressRespDTO {

    /**
     * 切片序号
     */
    private final int index;

    /**
     * 切片标题
     */
    private final String title;

    /**
     * 切片向量化状态
     */
    private final EmbeddingStatusEnum status;

    /**
     * 失败原因
     */
    private final String error;
}
