package com.mi.goffer.service.impl.hardware;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.mi.goffer.common.convention.exception.ClientException;
import com.mi.goffer.dao.entity.SessionsDO;
import com.mi.goffer.dao.mapper.SessionsMapper;
import com.mi.goffer.dto.req.HardwareControlReqDTO;
import com.mi.goffer.dto.resp.HardwareFrameRespDTO;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/22
 * @Description: 本机面试采集的设备绑定、定时测量和结束清理
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InterviewMonitor {

    private final HardwareStreams streams;
    private final DeviceLeaseStore leases;
    private final SessionsMapper sessions;
    private final VitalSignsWriter writer;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();

    @PostConstruct
    public void start() {
        worker.scheduleWithFixedDelay(this::sample, 1, 1, TimeUnit.SECONDS);
    }

    private SessionsDO find(String user, Long id) {
        return sessions.selectOne(Wrappers.lambdaQuery(SessionsDO.class)
                .select(SessionsDO::getSessionId, SessionsDO::getDeviceId, SessionsDO::getMonitorSource)
                .eq(SessionsDO::getSessionId, id).eq(SessionsDO::getUserId, user)
                .in(SessionsDO::getMode, 1, 2).eq(SessionsDO::getIsDeleted, 0)
                .eq(SessionsDO::getStatus, 0).isNull(SessionsDO::getInterviewEndTime));
    }

    public SessionsDO active(String user, Long id) {
        SessionsDO session = find(user, id);
        if (session == null) {
            throw new ClientException("面试已结束或不可访问");
        }
        return session;
    }

    public boolean bound(String user, Long id, PpgStream stream) {
        SessionsDO session = find(user, id);
        return session != null && stream.getDeviceId().equals(session.getDeviceId())
                && stream.getSource() == session.getMonitorSource();
    }

    /**
     * 单机内串行处理绑定和采样。先校验会话，再竞争 Redis 占用，条件更新失败时仅撤销本次任务。
     */
    public synchronized String control(String action, String user, String token, PpgStream stream,
                                       HardwareControlReqDTO request) {
        String device = stream.getDeviceId();
        Long id = request.getSessionId();
        boolean release = "release".equals(action);
        if (id != null && !release) {
            SessionsDO session = active(user, id);
            if (session.getDeviceId() != null && (!device.equals(session.getDeviceId())
                    || stream.getSource() != session.getMonitorSource())) {
                throw new ClientException("同一场面试只能重连原设备");
            }
        }
        String task = leases.control(action, user, token, device, request);
        if (release) {
            stream.clear(task);
            writer.stop(device);
        } else if (id != null && !"renew".equals(action)) {
            try {
                int updated = sessions.update(Wrappers.lambdaUpdate(SessionsDO.class)
                        .eq(SessionsDO::getSessionId, id).eq(SessionsDO::getUserId, user)
                        .eq(SessionsDO::getStatus, 0).eq(SessionsDO::getIsDeleted, 0)
                        .in(SessionsDO::getMode, 1, 2).isNull(SessionsDO::getInterviewEndTime)
                        .and(w -> w.isNull(SessionsDO::getDeviceId).or().eq(SessionsDO::getDeviceId, device)
                                .eq(SessionsDO::getMonitorSource, stream.getSource()))
                        .set(SessionsDO::getDeviceId, device).set(SessionsDO::getMonitorSource, stream.getSource())
                        .setSql("interview_start_time = COALESCE(interview_start_time, create_time)"));
                if (updated != 1) {
                    throw new ClientException("面试状态已变化，请重新连接");
                }
                writer.switchTask(device, task);
            } catch (RuntimeException ex) {
                leases.releaseTask(user, device, task);
                throw ex;
            }
        }
        return task;
    }

    /**
     * 后端独立计时，不依赖页面是否订阅 SSE，也不会因多个标签页重复写入。
     */
    private synchronized void sample() {
        for (PpgStream stream : streams.getAll()) {
            String device = stream.getDeviceId();
            try {
                DeviceLeaseStore.Lease state = leases.state(device);
                Long id = state.getSessionId();
                if (id == null) {
                    writer.stop(device);
                    continue;
                }
                String task = state.getCollectionId();
                if (stream.registered() == null || !bound(state.getOwner(), id, stream)) {
                    stop(stream, state);
                    continue;
                }
                HardwareFrameRespDTO frame = stream.frame(task, state.getStartedAt(),
                        System.currentTimeMillis(), leases.online(device));
                if (leases.state(device).matches(state.getOwner(), task)) {
                    writer.append(state, stream, frame);
                }
            } catch (RuntimeException ex) {
                log.warn("本轮面试监测不可用，异常类型 {}", ex.getClass().getSimpleName());
            }
        }
        writer.retry();
    }

    private void stop(PpgStream stream, DeviceLeaseStore.Lease state) {
        leases.releaseTask(state.getOwner(), stream.getDeviceId(), state.getCollectionId());
        stream.clear(state.getCollectionId());
        writer.stop(stream.getDeviceId());
    }

    /**
     * 评分完成仅结束对应面试，硬件异常不影响已生成的面试结果。
     */
    public synchronized void finish(String user, Long sessionId) {
        try {
            String device = leases.ownedDevice(user);
            PpgStream stream = streams.find(device);
            if (stream != null) {
                DeviceLeaseStore.Lease state = leases.state(device);
                if (user.equals(state.getOwner()) && Objects.equals(sessionId, state.getSessionId())) {
                    stop(stream, state);
                }
            }
        } catch (RuntimeException ex) {
            log.warn("面试监测将在后台重试清理，异常类型 {}", ex.getClass().getSimpleName());
        }
    }

    public synchronized void releaseOnLogout(String user) {
        String device = leases.ownedDevice(user);
        if (device != null) {
            leases.releaseOnLogout(user);
            writer.stop(device);
        }
    }

    @PreDestroy
    public synchronized void close() {
        worker.shutdownNow();
        writer.flush();
    }
}
