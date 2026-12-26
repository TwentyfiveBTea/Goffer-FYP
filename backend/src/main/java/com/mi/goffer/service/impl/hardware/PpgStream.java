package com.mi.goffer.service.impl.hardware;

import com.fasterxml.jackson.databind.JsonNode;
import com.mi.goffer.common.enums.MonitorSourceEnum;
import com.mi.goffer.dao.entity.DevicesDO;
import com.mi.goffer.dao.mapper.DevicesMapper;
import com.mi.goffer.dto.resp.HardwareFrameRespDTO;
import lombok.RequiredArgsConstructor;
import lombok.Getter;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/22
 * @Description: 单设备数据校验、分流与采集窗口管理
 */
@RequiredArgsConstructor
public class PpgStream {

    @Getter
    private final String deviceId;
    @Getter
    private final MonitorSourceEnum source;
    private final DevicesMapper devices;
    protected final DeviceLeaseStore leases;

    /**
     * 只保留正在采集的最近十秒。
     */
    private record Sample(long timestamp, int[] values) {}

    private final Deque<Sample> window = new ArrayDeque<>();
    private String stream;
    private String collection;
    private long sequence;
    private long lastSample;
    private long received;
    private long lost;

    public DevicesDO registered() {
        DevicesDO device = devices.selectById(deviceId);
        return device != null && Integer.valueOf(1).equals(device.getStatus()) && supports(device)
                ? device : null;
    }

    protected boolean supports(DevicesDO device) {
        return source.getCode().equals(device.getDeviceType());
    }

    protected synchronized void reset() {
        window.clear();
        collection = null;
        stream = null;
        lastSample = 0;
        sequence = 0;
    }

    /**
     * 回放没有单独心跳，只有未过期且通过校验的新包可以续在线状态。
     */
    public synchronized void accept(String topic, JsonNode packet, long now) {
        long latest = source == MonitorSourceEnum.REAL ? now + 1000 : now;
        String nextStream = packet.path("sessionId").asText("");
        long seq = packet.path("sequence").asLong();
        long start = packet.path("timestamp").asLong();
        JsonNode samples = packet.path("samples");
        if (!deviceId.equals(packet.path("deviceId").textValue()) || !source.getCode().equals(packet.path("source").textValue())
                || !packet.path("sessionId").isTextual() || !nextStream.matches("[a-zA-Z0-9_-]{1,64}")
                || !packet.path("sequence").isInt() || seq < 1
                || !packet.path("timestamp").isIntegralNumber() || !packet.path("timestamp").canConvertToLong() || start < now - 3000 || start > latest
                || !packet.path("sampleRate").isInt() || packet.path("sampleRate").intValue() != 25
                || !samples.isArray() || samples.isEmpty() || samples.size() > 25) {
            return;
        }
        long end = start + (samples.size() - 1) * 40L;
        boolean same = nextStream.equals(stream);
        if (end > latest || start <= lastSample || (same && seq <= sequence)) {
            return;
        }
        List<int[]> pairs = new ArrayList<>();
        for (JsonNode pair : samples) {
            if (!pair.isArray() || pair.size() != 2 || !valid(pair.get(0)) || !valid(pair.get(1))) {
                return;
            }
            pairs.add(new int[]{pair.get(0).intValue(), pair.get(1).intValue()});
        }
        if (registered() == null) {
            window.clear();
            return;
        }
        DeviceLeaseStore.Lease lease = leases.state(deviceId);
        String current = lease.getCollectionId();
        if (source == MonitorSourceEnum.REAL && (current == null || !current.equals(packet.path("collectionId").textValue()))) {
            return;
        }
        boolean continuing = current != null && current.equals(collection);
        if (!continuing) {
            received = 0;
            lost = 0;
            collection = current;
        }
        if (!continuing || !same || seq != sequence + 1 ||
                Math.abs(start - lastSample - 40) > (source == MonitorSourceEnum.REAL ? 1 : 0) || now - lastSample >= 3000) {
            window.clear();
        }
        if (current != null && start >= lease.getStartedAt()) {
            if (same && continuing && received > 0) {
                lost += seq - sequence - 1;
            }
            received++;
            for (int i = 0; i < pairs.size(); i++) {
                window.addLast(new Sample(start + i * 40L, pairs.get(i)));
            }
            while (window.size() > 250) {
                window.removeFirst();
            }
        }
        stream = nextStream;
        sequence = seq;
        lastSample = end;
        if (source == MonitorSourceEnum.REPLAY) {
            leases.heartbeat(deviceId);
        }
    }

    private boolean valid(JsonNode sample) {
        return sample.isInt() && sample.intValue() >= 0 && sample.intValue() < 262144;
    }

    public synchronized void clear(String id) {
        if (id.equals(collection)) {
            window.clear();
        }
    }

    public synchronized void expire(long now) {
        if (now - lastSample >= 10000) {
            window.clear();
        }
    }

    /**
     * 切换控制权后不返回上一任务的任何样本。延迟或异常期间停止估算。
     */
    public synchronized HardwareFrameRespDTO frame(String id, long started, long now, boolean online) {
        expire(now);
        boolean current = id.equals(collection);
        long age = now - (current && lastSample >= started ? lastSample : started);
        String state = "WARMING";
        if (!online) {
            state = "OFFLINE";
        } else if (age >= 10000) {
            state = "ERROR";
        } else if (age >= 3000) {
            state = "DELAYED";
        } else if (current && window.size() >= 200) {
            state = "READY";
        }
        List<int[]> samples = current && online ? window.stream().map(Sample::values).toList() : List.of();
        var frame = HardwareFrameRespDTO.builder().deviceId(deviceId).source(source.getCode()).collectionId(id)
                .timestamp(now).elapsedSeconds(Math.max(0, (now - started) / 1000)).state(state)
                .sampleRate(25).received(current ? received : 0).lost(current ? lost : 0).samples(samples);
        if ("READY".equals(state)) {
            PpgEstimator.estimate(samples, lastSample - window.getFirst().timestamp(), frame);
        }
        return frame.build();
    }
}
