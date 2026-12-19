package com.mi.goffer.dao.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Date;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 设备实体类
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
@TableName("devices")
public class DevicesDO {

    /**
     * 设备ID
     */
    @TableId(type = IdType.INPUT)
    private String deviceId;

    /**
     * 设备名称
     */
    private String deviceName;

    /**
     * 设备类型
     */
    private String deviceType;

    /**
     * 固件版本
     */
    private String firmwareVersion;

    /**
     * 启用状态，0禁用，1启用
     */
    private Integer status;

    /**
     * 最近上线时间
     */
    private Date lastOnlineTime;

    /**
     * 创建时间
     */
    @TableField(fill = FieldFill.INSERT)
    private Date createTime;

    /**
     * 更新时间
     */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Date updateTime;
}
