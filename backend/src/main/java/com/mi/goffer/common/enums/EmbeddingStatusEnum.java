package com.mi.goffer.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 切片向量化状态
 */
@Getter
@AllArgsConstructor
public enum EmbeddingStatusEnum {

    PENDING(0, "待处理"),
    READY(1, "成功"),
    FAILED(2, "失败");

    @EnumValue
    private final Integer code;
    private final String desc;
}
