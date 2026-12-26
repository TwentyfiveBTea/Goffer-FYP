package com.mi.goffer.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mi.goffer.common.convention.exception.ClientException;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/21
 * @Description: 使用现有向量模型连接配置进行批量请求与限流退避
 */
@Component
@RequiredArgsConstructor
public class KnowledgeEmbeddingClient {

    private final ObjectMapper mapper;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    @Value("${langchain4j.open-ai.embedding-model.base-url}")
    private String baseUrl;

    @Value("${langchain4j.open-ai.embedding-model.api-key}")
    private String apiKey;

    /**
     * 直接读取上游状态码和 Retry-After，避免 SDK 与任务层叠加重试。
     */
    public List<List<Double>> embed(String model, List<String> input, BooleanSupplier running)
            throws InterruptedException {
        HttpRequest request = request(model, input, Duration.ofSeconds(45));
        for (int attempt = 0; attempt <= 3; attempt++) {
            if (!running.getAsBoolean()) {
                return List.of();
            }
            long delay = 1000L << attempt;
            try {
                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                int status = response.statusCode();
                if (status == 200) {
                    return decode(response.body(), input.size());
                }
                if (status != 429 && status != 408 && status != 502 && status != 503 && status != 504 && status != 500) {
                    throw new ClientException("向量服务拒绝请求（HTTP " + status + "），请检查模型、权限和输入内容");
                }
                if (attempt == 3) {
                    throw new ClientException("向量服务暂不可用（HTTP " + status + "），已重试 3 次");
                }
                delay = Math.max(delay, retryAfter(response.headers().firstValue("Retry-After").orElse("")));
            } catch (IOException ex) {
                if (attempt == 3) {
                    throw new ClientException("向量服务连接失败或超时，已重试 3 次");
                }
            }
            while (delay > 0 && running.getAsBoolean()) {
                long sleep = Math.min(delay, 1000);
                Thread.sleep(sleep);
                delay -= sleep;
            }
        }
        throw new ClientException("向量请求失败");
    }

    /**
     * 在线向量查询仅超时重试一次，两个请求合计预留在管理端 10 秒超时内。
     */
    public List<Double> query(String model, String text) throws IOException, InterruptedException {
        HttpRequest request = request(model, List.of(text), Duration.ofSeconds(4));
        HttpResponse<String> response;
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (HttpTimeoutException timeout) {
            response = client.send(request, HttpResponse.BodyHandlers.ofString());
        }
        if (response.statusCode() != 200) {
            throw new IOException("向量查询失败，HTTP " + response.statusCode());
        }
        return decode(response.body(), 1).getFirst();
    }

    private HttpRequest request(String model, List<String> input, Duration timeout) {
        byte[] json;
        try {
            json = mapper.writeValueAsBytes(Map.of("model", model, "input", input, "encoding_format", "float"));
        } catch (IOException ex) {
            throw new ClientException("向量请求序列化失败");
        }
        return HttpRequest.newBuilder(URI.create(baseUrl.replaceAll("/+$", "") + "/embeddings"))
                .timeout(timeout).header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofByteArray(json)).build();
    }

    /**
     * 同时支持秒数和 HTTP 日期。无效提示回退到指数退避。
     */
    private long retryAfter(String header) {
        if (header.isBlank()) {
            return 0;
        }
        try {
            return Math.multiplyExact(Long.parseLong(header), 1000L);
        } catch (NumberFormatException | ArithmeticException ex) {
            try {
                return ZonedDateTime.parse(header, DateTimeFormatter.RFC_1123_DATE_TIME)
                        .toInstant().toEpochMilli() - System.currentTimeMillis();
            } catch (DateTimeParseException ignored) {
                return 0;
            }
        }
    }

    /**
     * 严格按照返回的 index 还原顺序，拒绝缺项、重复、非数值及无法参与余弦检索的向量。
     */
    private List<List<Double>> decode(String body, int count) {
        JsonNode data;
        try {
            data = mapper.readTree(body).path("data");
        } catch (IOException ex) {
            throw new ClientException("向量服务未返回有效 JSON");
        }
        if (!data.isArray() || data.size() != count) {
            throw new ClientException("向量数量与提交切片数不一致");
        }
        List<List<Double>> vectors = new ArrayList<>(Collections.nCopies(count, null));
        int dimension = 0;
        for (JsonNode entry : data) {
            JsonNode index = entry.path("index");
            JsonNode vector = entry.path("embedding");
            if (!index.isIntegralNumber() || !index.canConvertToInt() || index.intValue() < 0
                    || index.intValue() >= count || vectors.get(index.intValue()) != null) {
                throw new ClientException("向量服务返回的切片序号无效");
            }
            if (!vector.isArray() || vector.isEmpty() || (dimension > 0 && dimension != vector.size())) {
                throw new ClientException("向量为空或维度不一致");
            }
            dimension = vector.size();
            List<Double> values = new ArrayList<>(dimension);
            boolean nonZero = false;
            for (JsonNode value : vector) {
                if (!value.isNumber() || !Float.isFinite(value.floatValue())) {
                    throw new ClientException("向量包含无效数值");
                }
                nonZero |= value.floatValue() != 0;
                values.add(value.doubleValue());
            }
            if (!nonZero) {
                throw new ClientException("向量服务返回了零向量");
            }
            vectors.set(index.intValue(), values);
        }
        return vectors;
    }

    @PreDestroy
    public void close() {
        client.shutdownNow();
    }
}
