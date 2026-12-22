package com.mi.goffer.dto.req;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.util.UUID;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/22
 * @Description: 独立与面试监测控制请求
 */
@Getter
@Setter
public class HardwareControlReqDTO {

    /**
     * 当前页面的控制凭证
     */
    @NotNull
    private UUID controlId;

    /**
     * 续期、接管或释放时提供的采集编号
     */
    private UUID collectionId;

    /**
     * 本次面试编号，独立监测时为空。
     */
    private Long sessionId;
}
