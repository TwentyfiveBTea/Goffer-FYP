package com.mi.goffer.dto.resp;

import lombok.Builder;
import lombok.Getter;

import java.util.List;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/22
 * @Description: 独立监测的短时波形与测量结果
 */
@Getter
@Builder
public class HardwareFrameRespDTO {

    /**
     * 独立采集编号，与回放流标识分开
     */
    private final String collectionId;

    /**
     * 设备编号
     */
    private final String deviceId;

    /**
     * 数据来源
     */
    private final String source;

    /**
     * 本帧生成时间（毫秒）
     */
    private final long timestamp;

    /**
     * 当前采集时长（秒）
     */
    private final long elapsedSeconds;

    /**
     * 数据流状态
     */
    private final String state;

    /**
     * 信号质量，0无效、1较差、2良好
     */
    private final int signalQuality;

    /**
     * 每分钟心跳次数，无法计算时为空
     */
    private final Integer heartRate;

    /**
     * 未校准的血氧估算百分比
     */
    private final Double oxygenEstimate;

    /**
     * 每秒采样数
     */
    private final int sampleRate;

    /**
     * 本次采集收到的有效包数
     */
    private final long received;

    /**
     * 按流序号统计的缺包数
     */
    private final long lost;

    /**
     * 最近十秒内的红光和红外样本
     */
    private final List<int[]> samples;
}
