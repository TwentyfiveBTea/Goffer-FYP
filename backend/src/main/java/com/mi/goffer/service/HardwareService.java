package com.mi.goffer.service;

import com.mi.goffer.dto.req.HardwareControlReqDTO;
import com.mi.goffer.dto.resp.HardwareDeviceRespDTO;
import com.mi.goffer.dto.resp.HardwareFrameRespDTO;
import reactor.core.publisher.Flux;

import java.util.List;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/22
 * @Description: 用户端设备连接、独立监测与面试监测
 */
public interface HardwareService {

    /**
     * 返回可供当前面试或独立监测使用的设备，不披露其他占用者身份。
     */
    List<HardwareDeviceRespDTO> list(String userId, Long sessionId);

    /**
     * 根据操作及当前控制凭证更新独占状态，返回采集编号。
     */
    String control(String userId, String token, String deviceId, String action, HardwareControlReqDTO request);

    /**
     * 只推送当前用户自己的采集结果。退出、释放或任务切换时结束。
     */
    Flux<HardwareFrameRespDTO> stream(String userId, String token, String collectionId, Long sessionId);
}
