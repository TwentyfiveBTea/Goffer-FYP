package com.mi.goffer.service.impl.hardware;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mi.goffer.common.config.HardwareMqttConfig;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.springframework.stereotype.Component;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/22
 * @Description: 本机 EMQX 回放订阅，断线后重连并重新订阅
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReplaySubscriber {

    private final HardwareMqttConfig config;
    private final ReplayStream stream;
    private final ObjectMapper mapper;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
    private MqttClient client;
    private boolean unavailable;

    @PostConstruct
    public void start() {
        if (config.isEnabled()) {
            worker.scheduleWithFixedDelay(this::maintain, 0, 2, TimeUnit.SECONDS);
        }
    }

    private synchronized void maintain() {
        stream.expire(System.currentTimeMillis());
        if (client != null && client.isConnected()) {
            return;
        }
        try {
            if (client == null) {
                client = new MqttClient("tcp://127.0.0.1:" + config.getPort(), MqttClient.generateClientId(),
                        new MemoryPersistence());
                client.setTimeToWait(5000);
            }
            MqttConnectOptions options = new MqttConnectOptions();
            options.setConnectionTimeout(3);
            options.setKeepAliveInterval(10);
            if (config.getUsername() != null && !config.getUsername().isBlank()) {
                options.setUserName(config.getUsername());
                if (config.getPassword() != null) {
                    options.setPassword(config.getPassword().toCharArray());
                }
            }
            client.connect(options);
            client.subscribe(ReplayStream.TOPIC, 1, (topic, message) -> {
                if (message.isRetained() || !ReplayStream.TOPIC.equals(topic) || message.getPayload().length > 4096) {
                    return;
                }
                try {
                    stream.accept(mapper.readTree(message.getPayload()), System.currentTimeMillis());
                } catch (Exception ex) {
                    log.debug("跳过回放包，异常类型 {}", ex.getClass().getSimpleName());
                }
            });
            unavailable = false;
            log.info("已订阅本机回放设备");
        } catch (Exception ex) {
            if (!unavailable) {
                log.warn("本机 MQTT 订阅不可用，将自动重试，异常类型 {}", ex.getClass().getSimpleName());
                unavailable = true;
            }
            disconnect();
        }
    }

    private void disconnect() {
        if (client == null) {
            return;
        }
        try {
            client.disconnectForcibly(0, 500);
            client.close(true);
        } catch (Exception ex) {
            log.debug("回放客户端已断开，异常类型 {}", ex.getClass().getSimpleName());
        } finally {
            client = null;
        }
    }

    @PreDestroy
    public synchronized void close() {
        worker.shutdownNow();
        disconnect();
    }
}
