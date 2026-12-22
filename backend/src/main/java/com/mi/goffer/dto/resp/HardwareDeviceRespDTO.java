package com.mi.goffer.dto.resp;

import lombok.Builder;
import lombok.Getter;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/22
 * @Description: 当前用户可见的已登记设备与连接状态
 */
@Getter
@Builder
public class HardwareDeviceRespDTO {

    /**
     * 设备编号
     */
    private final String deviceId;

    /**
     * 设备名称
     */
    private final String name;

    /**
     * 登记来源
     */
    private final String source;

    /**
     * 固件版本，回放时可为空
     */
    private final String firmware;

    /**
     * 最近三十秒内是否收到有效数据
     */
    private final boolean online;

    /**
     * 是否已被占用
     */
    private final boolean occupied;

    /**
     * 仅本人可见的当前采集编号
     */
    private final String collectionId;

    /**
     * 仅本人可见的占用面试，使用字符串避免长整型精度丢失。
     */
    private final String sessionId;
}
