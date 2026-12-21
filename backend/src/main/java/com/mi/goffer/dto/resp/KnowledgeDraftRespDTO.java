package com.mi.goffer.dto.resp;

import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 草稿保存结果，冲突时返回待确认的版本标识
 */
@Getter
@AllArgsConstructor
@EqualsAndHashCode
public class KnowledgeDraftRespDTO {

    /**
     * 草稿保存提示
     */
    private final String message;

    /**
     * 版本冲突确认标识
     */
    private final String confirmation;

    /**
     * 文档版本标识
     */
    private final String documentId;
}
