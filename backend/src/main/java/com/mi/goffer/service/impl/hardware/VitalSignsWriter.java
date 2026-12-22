package com.mi.goffer.service.impl.hardware;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.mi.goffer.dao.entity.VitalSignsDO;
import com.mi.goffer.dto.resp.HardwareFrameRespDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/22
 * @Description: 面试测量结果批量写入，仅缓存数值和质量，不缓存原始波形
 */
@Slf4j
@Component
@RequiredArgsConstructor
class VitalSignsWriter {

    private static final String INSERT = """
            INSERT INTO vital_signs (vital_signs_id, user_id, session_id, device_id, monitor_source,
                collection_id, sequence_no, measurement_time, signal_quality, heart_rate, blood_oxygen)
            SELECT ?, user_id, session_id, device_id, monitor_source, ?, ?, ?, ?, ?, ?
              FROM sessions
             WHERE session_id = ? AND user_id = ? AND device_id = ? AND monitor_source = ?
               AND is_deleted = 0 AND (interview_end_time IS NULL OR interview_end_time >= ?)
            ON CONFLICT (collection_id, sequence_no) DO NOTHING
            """;

    private final JdbcTemplate jdbc;
    private final List<VitalSignsDO> pending = new ArrayList<>();
    private final Map<String, String> tasks = new HashMap<>();
    private final Map<String, Long> sequences = new HashMap<>();
    private long nextFlush;

    void switchTask(String device, String task) {
        if (!task.equals(tasks.get(device))) {
            stop(device);
            tasks.put(device, task);
        }
    }

    void stop(String device) {
        String old = tasks.remove(device);
        if (old != null) {
            sequences.remove(old);
            flush();
        }
    }

    void append(DeviceLeaseStore.Lease lease, PpgStream stream, HardwareFrameRespDTO frame) {
        String task = lease.getCollectionId();
        switchTask(stream.getDeviceId(), task);
        // 后端重启时 Redis 租约可能仍有效，从最后一条已持久化记录继续。
        long sequence = sequences.computeIfAbsent(task, key -> jdbc.queryForObject(
                "SELECT COALESCE(MAX(sequence_no), 0) FROM vital_signs WHERE collection_id = ?",
                Long.class, UUID.fromString(key))) + 1;
        sequences.put(task, sequence);
        if (pending.isEmpty()) {
            nextFlush = frame.getTimestamp() + 4000;
        }
        if (pending.size() >= 600) {
            log.warn("面试测量写入积压，丢弃最早的未写入结果");
            pending.remove(0);
        }
        pending.add(VitalSignsDO.builder().vitalSignsId(IdWorker.getId()).userId(lease.getOwner())
                .sessionId(lease.getSessionId()).deviceId(stream.getDeviceId()).monitorSource(stream.getSource())
                .collectionId(task).sequenceNo(sequence).heartRate(frame.getHeartRate())
                .bloodOxygen(frame.getOxygenEstimate() == null ? null : BigDecimal.valueOf(frame.getOxygenEstimate()))
                .signalQuality("READY".equals(frame.getState()) ? frame.getSignalQuality() : null)
                .measurementTime(Instant.ofEpochMilli(frame.getTimestamp()).atOffset(ZoneOffset.UTC)).build());
    }

    void retry() {
        if (!pending.isEmpty() && System.currentTimeMillis() >= nextFlush) {
            flush();
        }
    }

    void flush() {
        if (pending.isEmpty()) {
            return;
        }
        try {
            jdbc.batchUpdate(INSERT, pending, 100, (ps, row) -> {
                ps.setLong(1, row.getVitalSignsId());
                ps.setObject(2, UUID.fromString(row.getCollectionId()));
                ps.setLong(3, row.getSequenceNo());
                ps.setObject(4, row.getMeasurementTime());
                ps.setObject(5, row.getSignalQuality());
                ps.setObject(6, row.getHeartRate());
                ps.setBigDecimal(7, row.getBloodOxygen());
                ps.setLong(8, row.getSessionId());
                ps.setString(9, row.getUserId());
                ps.setString(10, row.getDeviceId());
                ps.setString(11, row.getMonitorSource().getCode());
                ps.setObject(12, row.getMeasurementTime());
            });
            pending.clear();
        } catch (RuntimeException ex) {
            nextFlush = System.currentTimeMillis() + 5000;
            log.warn("面试测量结果将在下一批重试，异常类型 {}", ex.getClass().getSimpleName());
        }
    }
}
