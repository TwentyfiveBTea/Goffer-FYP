package com.mi.goffer.common.util;

import com.mi.goffer.common.config.KnowledgeStorageConfig;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

import java.net.URI;
import java.time.Duration;
import java.util.stream.Stream;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 知识库 Markdown 原文的私有对象存储
 */
@Component
@RequiredArgsConstructor
public class KnowledgeStorage {

    private final KnowledgeStorageConfig config;
    private S3Client client;

    /**
     * 仅访问原文时初始化，禁止回退到头像或系统默认凭证。
     */
    private synchronized S3Client client() {
        if (client == null) {
            if (!Stream.of(config.getEndpoint(), config.getRegion(), config.getBucket(), config.getAccessKey(),
                    config.getSecretKey()).allMatch(StringUtils::hasText)) {
                throw SdkClientException.create("缺少知识库 MinIO 配置");
            }
            client = S3Client.builder().endpointOverride(URI.create(config.getEndpoint()))
                    .region(Region.of(config.getRegion()))
                    .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(
                            config.getAccessKey(), config.getSecretKey())))
                    .forcePathStyle(config.isPathStyle())
                    .overrideConfiguration(c -> c.apiCallTimeout(Duration.ofSeconds(20)))
                    .build();
        }
        return client;
    }

    /**
     * 每个版本分配新键，禁止覆盖。
     */
    public void put(String key, byte[] bytes) {
        client().putObject(b -> b.bucket(config.getBucket()).key(key).ifNoneMatch("*")
                .contentType("text/markdown; charset=utf-8"), RequestBody.fromBytes(bytes));
    }

    /**
     * 只接受数据库记录的对象键。
     */
    public byte[] read(String key) {
        return client().getObjectAsBytes(b -> b.bucket(config.getBucket()).key(key)).asByteArray();
    }

    /**
     * 数据库写入失败时补偿清理本次对象。
     */
    public void discard(String key) {
        client().deleteObject(b -> b.bucket(config.getBucket()).key(key));
    }

    @PreDestroy
    public void close() {
        if (client != null) {
            client.close();
        }
    }
}
