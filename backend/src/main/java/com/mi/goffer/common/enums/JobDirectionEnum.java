package com.mi.goffer.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 知识适用岗位
 */
@Getter
@AllArgsConstructor
public enum JobDirectionEnum {

    COMMON(0, "通用"),
    BACKEND(1, "后端"),
    FRONTEND(2, "前端");

    @EnumValue
    private final Integer code;
    private final String desc;
}
