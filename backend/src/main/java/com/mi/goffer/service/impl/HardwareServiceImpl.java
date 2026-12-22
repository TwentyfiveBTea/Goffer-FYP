package com.mi.goffer.service.impl;

import com.mi.goffer.common.convention.exception.ClientException;
import com.mi.goffer.common.util.JwtUtil;
import com.mi.goffer.dao.entity.DevicesDO;
import com.mi.goffer.dto.req.HardwareControlReqDTO;
import com.mi.goffer.dto.resp.HardwareDeviceRespDTO;
import com.mi.goffer.dto.resp.HardwareFrameRespDTO;
import com.mi.goffer.service.HardwareService;
import com.mi.goffer.service.impl.hardware.DeviceLeaseStore;
import com.mi.goffer.service.impl.hardware.HardwareStreams;
import com.mi.goffer.service.impl.hardware.InterviewMonitor;
import com.mi.goffer.service.impl.hardware.PpgStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/22
 * @Description: 独立监测及面试采集控制与本人实时数据推送
 */
@Service
@RequiredArgsConstructor
public class HardwareServiceImpl implements HardwareService {

    private final DeviceLeaseStore leases;
    private final HardwareStreams streams;
    private final JwtUtil jwt;
    private final InterviewMonitor monitor;

    @Override
    public List<HardwareDeviceRespDTO> list(String userId, Long sessionId) {
        String bound = sessionId == null ? null : monitor.active(userId, sessionId).getDeviceId();
        List<HardwareDeviceRespDTO> result = new ArrayList<>();
        for (PpgStream stream : streams.getAll()) {
            DevicesDO device = stream.registered();
            if (device == null || (bound != null && !bound.equals(device.getDeviceId()))) {
                continue;
            }
            String id = device.getDeviceId();
            DeviceLeaseStore.Lease state = leases.state(id);
            result.add(HardwareDeviceRespDTO.builder().deviceId(id).name(device.getDeviceName())
                    .firmware(device.getFirmwareVersion()).source(stream.getSource().getCode()).online(leases.online(id))
                    .occupied(state.getOwner() != null)
                    .sessionId(userId.equals(state.getOwner()) && state.getSessionId() != null
                            ? state.getSessionId().toString() : null)
                    .collectionId(userId.equals(state.getOwner()) ? state.getCollectionId() : null).build());
        }
        return result;
    }

    @Override
    public String control(String userId, String token, String deviceId, String action, HardwareControlReqDTO request) {
        PpgStream stream = streams.find(deviceId);
        if (stream == null || (!"release".equals(action) && stream.registered() == null)) {
            throw new ClientException("设备未登记或已禁用");
        }
        return monitor.control(action, userId, token, stream, request);
    }

    @Override
    public Flux<HardwareFrameRespDTO> stream(String userId, String token, String collectionId, Long sessionId) {
        String deviceId = leases.ownedDevice(userId);
        PpgStream stream = streams.find(deviceId);
        if (stream == null || stream.registered() == null || !authorized(userId, collectionId, sessionId, stream)) {
            throw new ClientException("当前采集已失效或无权访问");
        }
        return Flux.interval(Duration.ZERO, Duration.ofSeconds(1))
                .onBackpressureLatest()
                .publishOn(Schedulers.boundedElastic(), 1)
                .handle((tick, sink) -> {
                    DeviceLeaseStore.Lease state = leases.state(deviceId);
                    if (!state.matches(userId, collectionId) || !Objects.equals(sessionId, state.getSessionId())
                            || !jwt.isCurrentToken(userId, token)
                            || stream.registered() == null) {
                        sink.complete();
                        return;
                    }
                    HardwareFrameRespDTO frame = stream.frame(collectionId, state.getStartedAt(),
                            System.currentTimeMillis(), leases.online(deviceId));
                    if (authorized(userId, collectionId, sessionId, stream)) {
                        sink.next(frame);
                    } else {
                        sink.complete();
                    }
                });
    }

    private boolean authorized(String userId, String collectionId, Long sessionId, PpgStream stream) {
        DeviceLeaseStore.Lease state = leases.state(stream.getDeviceId());
        return state.matches(userId, collectionId) && Objects.equals(sessionId, state.getSessionId())
                && (sessionId == null || monitor.bound(userId, sessionId, stream));
    }
}
