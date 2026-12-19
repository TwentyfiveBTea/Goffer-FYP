package com.mi.goffer.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 知识导入任务类型
 */
@Getter
@AllArgsConstructor
public enum KnowledgeTaskTypeEnum {

    IMPORT(0, "导入"),
    RECHUNK(1, "重新切分"),
    REEMBED(2, "重新向量化");

    @EnumValue
    private final Integer code;
    private final String desc;
}
