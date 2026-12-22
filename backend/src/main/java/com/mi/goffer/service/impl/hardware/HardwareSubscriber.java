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

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/22
 * @Description: 分别维护本机回放与实体设备连接，实体设备仅允许双向 TLS
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HardwareSubscriber {

    private final HardwareMqttConfig config;
    private final HardwareStreams streams;
    private final ObjectMapper mapper;
    private final ScheduledExecutorService worker = Executors.newScheduledThreadPool(2);
    private List<Connection> connections = List.of();

    @PostConstruct
    public void start() {
        if (config.isEnabled()) {
            connections = streams.getAll().stream().map(Connection::new).toList();
            connections.forEach(connection -> worker.scheduleWithFixedDelay(connection::maintain, 0, 1, TimeUnit.SECONDS));
        }
    }

    @PreDestroy
    public void close() {
        worker.shutdownNow();
        connections.forEach(Connection::disconnect);
    }

    private SSLContext tls(Path directory) throws Exception {
        char[] password = Files.readString(directory.resolve("password")).strip().toCharArray();
        KeyStore keys = KeyStore.getInstance("PKCS12");
        try (var input = Files.newInputStream(directory.resolve("client.p12"))) {
            keys.load(input, password);
        }
        KeyManagerFactory identity = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        identity.init(keys, password);
        KeyStore trust = KeyStore.getInstance(KeyStore.getDefaultType());
        trust.load(null, null);
        try (var input = Files.newInputStream(directory.resolve("ca.pem"))) {
            trust.setCertificateEntry("sensor", CertificateFactory.getInstance("X.509").generateCertificate(input));
        }
        TrustManagerFactory authority = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        authority.init(trust);
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(identity.getKeyManagers(), authority.getTrustManagers(), null);
        return context;
    }

    @RequiredArgsConstructor
    private class Connection {

        private final PpgStream stream;
        private MqttClient client;
        private boolean unavailable;

        private synchronized void maintain() {
            try {
                stream.expire(System.currentTimeMillis());
                String prefix = "goffer/" + stream.getDeviceId() + "/";
                if (client == null || !client.isConnected()) {
                    disconnect();
                    connect(prefix);
                    unavailable = false;
                    log.info("已订阅{}", stream.getSource().getDesc());
                }
                if (stream instanceof SensorStream sensor) {
                    Map<String, Object> command = sensor.command(System.currentTimeMillis());
                    if (command != null) {
                        client.publish(prefix + "command", mapper.writeValueAsBytes(command), 1, false);
                    }
                }
            } catch (Exception ex) {
                if (!unavailable) {
                    log.warn("{} MQTT 连接不可用，将自动重试，异常类型 {}", stream.getSource().getDesc(), ex.getClass().getSimpleName());
                    unavailable = true;
                }
                disconnect();
            }
        }

        private void connect(String prefix) throws Exception {
            MqttConnectOptions options = new MqttConnectOptions();
            options.setConnectionTimeout(3);
            options.setKeepAliveInterval(10);
            String address = "tcp://127.0.0.1:" + config.getPort();
            List<String> topics = List.of("ppg");
            if (stream instanceof SensorStream sensor) {
                sensor.offline();
                address = "ssl://127.0.0.1:8883";
                options.setSocketFactory(tls(sensor.getDirectory()).getSocketFactory());
                options.setHttpsHostnameVerificationEnabled(true);
                topics = List.of("reply", "ppg", "status", "heartbeat");
            } else if (config.getUsername() != null && !config.getUsername().isBlank()) {
                options.setUserName(config.getUsername());
                if (config.getPassword() != null) {
                    options.setPassword(config.getPassword().toCharArray());
                }
            }
            client = new MqttClient(address, MqttClient.generateClientId(), new MemoryPersistence());
            client.setTimeToWait(5000);
            client.connect(options);
            for (String name : topics) {
                client.subscribe(prefix + name, 1, (topic, message) -> {
                    if (message.isRetained() || !(prefix + name).equals(topic) || message.getPayload().length > 4096) {
                        return;
                    }
                    try {
                        stream.accept(name, mapper.readTree(message.getPayload()), System.currentTimeMillis());
                    } catch (Exception ex) {
                        log.debug("跳过设备消息，异常类型 {}", ex.getClass().getSimpleName());
                    }
                });
            }
        }

        private synchronized void disconnect() {
            if (client == null) {
                return;
            }
            try {
                client.disconnectForcibly(0, 500);
                client.close(true);
            } catch (Exception ex) {
                log.debug("设备客户端已断开，异常类型 {}", ex.getClass().getSimpleName());
            } finally {
                client = null;
            }
        }
    }
}
