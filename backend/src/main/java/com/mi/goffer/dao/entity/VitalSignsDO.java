package com.mi.goffer.dao.entity;

import com.baomidou.mybatisplus.annotation.*;
import com.mi.goffer.common.enums.MonitorSourceEnum;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Date;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 生理监测记录实体类
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
@TableName("vital_signs")
public class VitalSignsDO {

    /**
     * 生理监测记录ID
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long vitalSignsId;

    /**
     * 用户ID
     */
    private String userId;

    /**
     * 面试会话ID
     */
    private Long sessionId;

    /**
     * 设备编号
     */
    private String deviceId;

    /**
     * 监测来源
     */
    private MonitorSourceEnum monitorSource;

    /**
     * 采集任务UUID
     */
    private String collectionId;

    /**
     * 任务内测量序号
     */
    private Long sequenceNo;

    /**
     * 心率（BPM）
     */
    private Integer heartRate;

    /**
     * 血氧饱和度（百分比）
     */
    private BigDecimal bloodOxygen;

    /**
     * 信号质量，0无效，1较差，2良好，空值表示未评估
     */
    private Integer signalQuality;

    /**
     * 测量时间，精确到毫秒
     */
    private OffsetDateTime measurementTime;

    /**
     * 入库时间
     */
    @TableField(fill = FieldFill.INSERT)
    private Date createTime;
}
