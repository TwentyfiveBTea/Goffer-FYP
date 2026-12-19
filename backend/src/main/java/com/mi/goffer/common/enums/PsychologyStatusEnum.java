package com.mi.goffer.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 心理回顾生成状态
 */
@Getter
@AllArgsConstructor
public enum PsychologyStatusEnum {

    PENDING(0, "未生成"),
    RUNNING(1, "生成中"),
    COMPLETED(2, "成功"),
    FAILED(3, "失败"),
    INSUFFICIENT(4, "自述不足");

    @EnumValue
    private final Integer code;
    private final String desc;
}
