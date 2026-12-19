package com.mi.goffer.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 知识导入任务状态
 */
@Getter
@AllArgsConstructor
public enum KnowledgeTaskStatusEnum {

    PENDING(0, "等待"),
    RUNNING(1, "执行中"),
    COMPLETED(2, "完成"),
    PARTIAL_FAILURE(3, "部分失败"),
    FAILED(4, "失败"),
    CANCELLED(5, "已取消");

    @EnumValue
    private final Integer code;
    private final String desc;
}
