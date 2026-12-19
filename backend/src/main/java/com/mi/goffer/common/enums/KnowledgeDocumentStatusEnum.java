package com.mi.goffer.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 知识文档状态
 */
@Getter
@AllArgsConstructor
public enum KnowledgeDocumentStatusEnum {

    DRAFT(0, "草稿"),
    PROCESSING(1, "处理中"),
    READY(2, "就绪"),
    FAILED(3, "失败");

    @EnumValue
    private final Integer code;
    private final String desc;
}
