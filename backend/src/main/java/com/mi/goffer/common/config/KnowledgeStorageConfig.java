package com.mi.goffer.common.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 知识库私有桶连接参数，与用户头像存储隔离
 */
@Getter
@Setter
@Configuration
@ConfigurationProperties(prefix = "knowledge.s3")
public class KnowledgeStorageConfig {

    /**
     * 私有存储服务地址
     */
    private String endpoint;
    /**
     * 所属区域
     */
    private String region;
    /**
     * 知识库桶名
     */
    private String bucket;
    /**
     * 应用访问标识
     */
    private String accessKey;
    /**
     * 应用访问密钥
     */
    private String secretKey;
    /**
     * 使用路径形式访问存储桶
     */
    private boolean pathStyle = true;
}
