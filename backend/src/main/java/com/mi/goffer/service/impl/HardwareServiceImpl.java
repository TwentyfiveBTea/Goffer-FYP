package com.mi.goffer.service.impl;

import com.mi.goffer.common.convention.exception.ClientException;
import com.mi.goffer.common.util.JwtUtil;
import com.mi.goffer.dao.entity.DevicesDO;
import com.mi.goffer.dto.req.HardwareControlReqDTO;
import com.mi.goffer.dto.resp.HardwareDeviceRespDTO;
import com.mi.goffer.dto.resp.HardwareFrameRespDTO;
import com.mi.goffer.service.HardwareService;
import com.mi.goffer.service.impl.hardware.DeviceLeaseStore;
import com.mi.goffer.service.impl.hardware.ReplayStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.util.List;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/22
 * @Description: 独立采集控制与本人实时数据推送
 */
@Service
@RequiredArgsConstructor
public class HardwareServiceImpl implements HardwareService {

    private final DeviceLeaseStore leases;
    private final ReplayStream replay;
    private final JwtUtil jwt;

    @Override
    public List<HardwareDeviceRespDTO> list(String userId) {
        DevicesDO device = replay.registered();
        if (device == null) {
            return List.of();
        }
        String id = device.getDeviceId();
        DeviceLeaseStore.Lease state = leases.state(id);
        return List.of(HardwareDeviceRespDTO.builder().deviceId(id).name(device.getDeviceName())
                .firmware(device.getFirmwareVersion()).source(device.getDeviceType()).online(leases.online(id))
                .occupied(state.getOwner() != null).collectionId(userId.equals(state.getOwner()) ? state.getCollectionId() : null)
                .build());
    }

    @Override
    public String control(String userId, String token, String deviceId, String action, HardwareControlReqDTO request) {
        if (!ReplayStream.ID.equals(deviceId) || (!"release".equals(action) && replay.registered() == null)) {
            throw new ClientException("设备未登记或已禁用");
        }
        String id = leases.control(action, userId, token, deviceId, request);
        if ("release".equals(action)) {
            replay.clear(id);
        }
        return id;
    }

    @Override
    public Flux<HardwareFrameRespDTO> stream(String userId, String token, String collectionId) {
        if (replay.registered() == null || !leases.state(ReplayStream.ID).matches(userId, collectionId)) {
            throw new ClientException("当前采集已失效或无权访问");
        }
        return Flux.interval(Duration.ZERO, Duration.ofSeconds(1))
                .onBackpressureLatest()
                .publishOn(Schedulers.boundedElastic(), 1)
                .handle((tick, sink) -> {
                    DeviceLeaseStore.Lease state = leases.state(ReplayStream.ID);
                    if (!state.matches(userId, collectionId) || !jwt.isCurrentToken(userId, token)
                            || replay.registered() == null) {
                        sink.complete();
                        return;
                    }
                    HardwareFrameRespDTO frame = replay.frame(collectionId, state.getStartedAt(),
                            System.currentTimeMillis(), leases.online(ReplayStream.ID));
                    if (leases.state(ReplayStream.ID).matches(userId, collectionId)) {
                        sink.next(frame);
                    } else {
                        sink.complete();
                    }
                });
    }
}
