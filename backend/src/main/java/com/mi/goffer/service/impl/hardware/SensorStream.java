package com.mi.goffer.service.impl.hardware;

import com.fasterxml.jackson.databind.JsonNode;
import com.mi.goffer.common.enums.MonitorSourceEnum;
import com.mi.goffer.dao.entity.DevicesDO;
import com.mi.goffer.dao.mapper.DevicesMapper;
import lombok.Getter;

import java.nio.file.Path;
import java.util.Map;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/22
 * @Description: 实体设备会话与采集确认，只有心跳续在线，只有当前任务可送入采样窗口
 */
class SensorStream extends PpgStream {

    private static final String FIRMWARE = "goffer-ppg-1";
    @Getter
    private final Path directory;
    private String session;
    private String confirmed;
    private long lastHeartbeat;
    private String requested;
    private long sentAt;

    SensorStream(String id, DevicesMapper devices, DeviceLeaseStore leases, Path directory) {
        super(id, MonitorSourceEnum.REAL, devices, leases);
        this.directory = directory;
    }

    @Override
    protected boolean supports(DevicesDO device) {
        return "MAX30102".equals(device.getDeviceType()) && FIRMWARE.equals(device.getFirmwareVersion());
    }

    synchronized void offline() {
        session = null;
        requested = null;
        confirmed = null;
        reset();
        leases.offline(getDeviceId());
    }

    @Override
    public synchronized void accept(String topic, JsonNode packet, long now) {
        String boot = packet.path("sessionId").textValue();
        JsonNode timestamp = packet.path("timestamp");
        if (!getDeviceId().equals(packet.path("deviceId").textValue())
                || !getSource().getCode().equals(packet.path("source").textValue())
                || boot == null || !boot.matches("[a-f0-9]{32}")) {
            return;
        }
        if ("status".equals(topic) || "heartbeat".equals(topic)) {
            if (!packet.path("online").isBoolean() || !FIRMWARE.equals(packet.path("firmware").textValue())) {
                return;
            }
            // 遗嘱在建连时生成，只能结束同一次连接。
            if (!packet.path("online").booleanValue()) {
                if ("status".equals(topic) && boot.equals(session)) {
                    offline();
                }
                return;
            }
            if (!timestamp.isIntegralNumber() || !timestamp.canConvertToLong() || timestamp.longValue() <= lastHeartbeat
                    || timestamp.longValue() < now - 5000 || timestamp.longValue() > now + 1000 || registered() == null) {
                return;
            }
            if (!boot.equals(session) || !leases.online(getDeviceId())) {
                reset();
                requested = null;
                confirmed = null;
                session = boot;
            }
            lastHeartbeat = timestamp.longValue();
            leases.heartbeat(getDeviceId());
            return;
        }
        String task = packet.path("collectionId").textValue();
        if (!boot.equals(session) || task == null || task.isEmpty() || !task.equals(requested)
                || !leases.online(getDeviceId())) {
            return;
        }
        if ("reply".equals(topic) && "START".equals(packet.path("action").textValue())
                && packet.path("commandTime").asLong() == sentAt && packet.path("ok").isBoolean()
                && packet.path("ok").booleanValue()) {
            confirmed = task;
        } else if ("ppg".equals(topic) && task.equals(confirmed)) {
            super.accept(topic, packet, now);
        }
    }

    /**
     * 每秒对账，任务改变立即发指令。重发用于丢包恢复和设备侧失联停采。
     */
    synchronized Map<String, Object> command(long now) {
        if (session == null) {
            return null;
        }
        if (!leases.online(getDeviceId())) {
            offline();
            return null;
        }
        String task = registered() == null ? null : leases.state(getDeviceId()).getCollectionId();
        String next = task == null ? "" : task;
        if (!next.equals(requested)) {
            requested = next;
            confirmed = null;
            reset();
        } else if (now - sentAt < 4000) {
            return null;
        }
        sentAt = now;
        return Map.of("deviceId", getDeviceId(), "sessionId", session, "collectionId", next,
                "action", next.isEmpty() ? "STOP" : "START", "timestamp", now);
    }
}
