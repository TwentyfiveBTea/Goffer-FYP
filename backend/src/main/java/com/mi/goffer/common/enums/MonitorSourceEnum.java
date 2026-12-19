package com.mi.goffer.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 生理监测来源
 */
@Getter
@AllArgsConstructor
public enum MonitorSourceEnum {

    REAL("REAL", "实体设备"),
    REPLAY("REPLAY", "模拟回放");

    @EnumValue
    private final String code;
    private final String desc;
}
