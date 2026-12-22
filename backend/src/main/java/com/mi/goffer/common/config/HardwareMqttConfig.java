package com.mi.goffer.common.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/22
 * @Description: 限回环访问的本机回放订阅配置
 */
@Getter
@Setter
@Component
@ConfigurationProperties("hardware.mqtt")
public class HardwareMqttConfig {

    /**
     * 禁用后不启动 MQTT 客户端。
     */
    private boolean enabled = true;

    /**
     * 本机 EMQX MQTT 端口。
     */
    private int port = 1883;

    /**
     * 本机启用认证后的订阅账号。
     */
    private String username;

    /**
     * 订阅账号密码。
     */
    private String password;
}
